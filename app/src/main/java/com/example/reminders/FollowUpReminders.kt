package com.example.reminders

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.AppDatabase
import com.example.data.local.TaskEntity
import com.example.transcribe.noteAsText
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One follow-up as the ringing screen shows it. */
data class DueReminder(
    val task: String,
    val who: String,
    val reason: String,
    val detail: String = "",
    val phone: String = "",
    val doctype: String = "",
    val docname: String = "",
    /** Calls ring; any other task only notifies. */
    val isCall: Boolean = true
)

/**
 * Rings the phone when a follow-up call is due. Only one alarm is ever set, for the next follow-up; everything
 * due by then rings together. The alarm lives in Android, so it works offline and with the app closed.
 */
class FollowUpReminders(
    private val context: Context,
    private val database: AppDatabase,
    private val signedIn: Flow<Boolean>,
    private val rules: Flow<ReminderRules>,
    private val alarm: ReminderAlarm = ReminderAlarm(context),
    private val states: RingStateStore = RingStateStore(context),
    private val now: () -> Long = System::currentTimeMillis
) {
    private val lock = Mutex()
    @Volatile private var holdUntilMs = 0L

    /** Keeps the alarm right whenever the tasks, the settings or the sign-in change. */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(
                database.taskDao().observeAll(),
                rules.distinctUntilChanged(),
                signedIn.distinctUntilChanged()
            ) { _, _, _ -> }.debounce(500).collect { reschedule() }
        }
    }

    suspend fun reschedule() = lock.withLock { setNextAlarm() }

    /** The follow-ups to ring for now, already counted as rung. Empty when there is nothing left to do. */
    suspend fun takeDue(): List<DueReminder> = lock.withLock {
        val at = now()
        val due = upcoming().filter { (_, ringAt) -> ringAt <= at + EARLY_MS }.map { it.first }
        val held = states.all()
        states.put(due.associate { task ->
            val key = task.dueDate.trim()
            val rings = held[task.name]?.takeIf { it.due == key }?.rings ?: 0
            task.name to RingState(key, rings = rings + 1, lastRungMs = at)
        })
        setNextAlarm()
        due.map { describe(it) }
    }

    /** The rep is on a call: look again in a little while. */
    suspend fun postpone(ms: Long) = lock.withLock {
        holdUntilMs = now() + ms
        setNextAlarm()
    }

    suspend fun snooze(tasks: List<String>, choice: Snooze) {
        val until = choice.until(now(), rules.first(), TimeZone.getDefault())
        update(tasks) { RingState(it, snoozedUntilMs = until) }
    }

    /** The rep called or finished it, so it does not ring again for this due date. */
    suspend fun handled(tasks: List<String>) = update(tasks) { RingState(it, rings = MAX_RINGS, lastRungMs = now()) }

    /** The still open ones among [tasks], for the ringing screen. */
    suspend fun load(tasks: List<String>): List<DueReminder> =
        tasks.mapNotNull { database.taskDao().getByName(it) }.filter { !it.isCompleted }.map { describe(it) }

    private suspend fun update(tasks: List<String>, change: (due: String) -> RingState) = lock.withLock {
        states.put(tasks.mapNotNull { database.taskDao().getByName(it) }.associate { it.name to change(it.dueDate.trim()) })
        setNextAlarm()
    }

    private suspend fun setNextAlarm() {
        val next = upcoming().minOfOrNull { it.second }
        if (next == null) alarm.cancel() else alarm.set(maxOf(next, holdUntilMs))
    }

    private suspend fun upcoming(): List<Pair<TaskEntity, Long>> {
        // With notifications off there is nothing to show, and a phone ringing for no visible reason is worse.
        if (!signedIn.first() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return emptyList()
        }
        val tasks = database.taskDao().getAll()
        if (tasks.isNotEmpty()) states.keepOnly(tasks.map { it.name }.toSet())
        val current = rules.first()
        val held = states.all()
        return tasks.mapNotNull { task ->
            nextRingAt(task, held[task.name], current, now(), TimeZone.getDefault())?.let { task to it }
        }
    }

    /** CRM tasks only point at a lead or deal; the name and number come from the copy on this phone. */
    private suspend fun describe(task: TaskEntity): DueReminder {
        val (name, phone) = when (task.referenceDoctype) {
            "CRM Lead", "Lead" -> database.leadDao().getByName(task.referenceDocname)
                ?.let { it.leadName to it.mobileNo.ifBlank { it.phone } }
            "CRM Deal", "Opportunity" -> database.dealDao().getByName(task.referenceDocname)
                ?.let { it.contactName.ifBlank { it.dealTitle } to it.phone }
            "Contact" -> database.contactDao().observeByName(task.referenceDocname).first()
                ?.let { it.fullName to it.mobileNo.ifBlank { it.phone } }
            else -> null
        } ?: ("" to "")
        val detail = noteAsText(task.description).trim()
        return DueReminder(
            task = task.name,
            who = name.ifBlank { task.title },
            reason = task.title,
            detail = if (detail == task.title) "" else detail,
            phone = task.phone.ifBlank { phone },
            doctype = task.referenceDoctype,
            docname = task.referenceDocname,
            isCall = task.isCallTask()
        )
    }

    private companion object {
        const val EARLY_MS = 30_000L
    }
}
