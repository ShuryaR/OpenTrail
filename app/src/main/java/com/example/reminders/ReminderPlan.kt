package com.example.reminders

import com.example.data.local.TaskEntity
import com.example.tasks.TaskKind
import com.example.tasks.isOpen
import com.example.tasks.taskKind
import java.util.Calendar
import java.util.TimeZone

/** When follow-ups may ring. Times are minutes after midnight, on the phone's clock. */
data class ReminderRules(
    val enabled: Boolean = true,
    val startMinute: Int = 9 * 60 + 30,
    val endMinute: Int = 19 * 60,
    /** When a task with a date but no time rings. */
    val dateOnlyMinute: Int = 10 * 60
)

/** What has already happened for a task's [due] date. A new due date starts again from nothing. */
data class RingState(val due: String, val rings: Int = 0, val lastRungMs: Long = 0L, val snoozedUntilMs: Long = 0L)

/** A call rings once, then once more if nobody answers. Other tasks only notify, once. */
const val MAX_RINGS = 2
const val REPEAT_AFTER_MS = 15 * 60_000L

/** Older than this and it is not worth ringing; Recents still lists it as overdue. Stops a backlog ringing on first use. */
private const val TOO_LATE_MS = 24 * 3_600_000L

private val DUE = Regex("^(\\d{4})-(\\d{2})-(\\d{2})(?:[ T](\\d{2}):(\\d{2}))?")

fun TaskEntity.isCallTask(): Boolean = taskKind(title) == TaskKind.CALL

/** When [task] should ring, or notify, next, never before [nowMs]; null when it should not. */
fun nextRingAt(task: TaskEntity, state: RingState?, rules: ReminderRules, nowMs: Long, zone: TimeZone): Long? {
    if (!rules.enabled || !task.isOpen()) return null
    val current = state?.takeIf { it.due == task.dueDate.trim() }
    val wanted = when {
        current == null || (current.rings == 0 && current.snoozedUntilMs == 0L) -> dueAt(task.dueDate, rules, zone) ?: return null
        current.rings == 0 -> current.snoozedUntilMs
        current.rings < (if (task.isCallTask()) MAX_RINGS else 1) -> current.lastRungMs + REPEAT_AFTER_MS
        else -> return null
    }
    if (wanted < nowMs - TOO_LATE_MS) return null
    return intoWorkingHours(maxOf(wanted, nowMs), rules, zone)
}

/** The moment a CRM due date means. The CRM stores a date without a time as midnight. */
fun dueAt(dueDate: String, rules: ReminderRules, zone: TimeZone): Long? {
    val (year, month, day, hour, minute) = DUE.find(dueDate.trim())?.destructured ?: return null
    val minutes = (hour.toIntOrNull() ?: 0) * 60 + (minute.toIntOrNull() ?: 0)
    return runCatching {
        Calendar.getInstance(zone).apply {
            isLenient = false
            clear()
            set(year.toInt(), month.toInt() - 1, day.toInt())
            timeInMillis // checks the date before the time is added
            setMinuteOfDay(if (minutes == 0) rules.dateOnlyMinute else minutes)
        }.timeInMillis
    }.getOrNull()
}

/** [atMs], or the next time work starts when that falls outside working hours. */
fun intoWorkingHours(atMs: Long, rules: ReminderRules, zone: TimeZone): Long {
    if (rules.endMinute <= rules.startMinute) return atMs
    val at = Calendar.getInstance(zone).apply { timeInMillis = atMs }
    val minute = at.get(Calendar.HOUR_OF_DAY) * 60 + at.get(Calendar.MINUTE)
    if (minute in rules.startMinute until rules.endMinute) return atMs
    if (minute >= rules.endMinute) at.add(Calendar.DAY_OF_MONTH, 1)
    at.setMinuteOfDay(rules.startMinute)
    return at.timeInMillis
}

/** The snooze choices on the ringing screen. */
enum class Snooze(val label: String) {
    TEN_MINUTES("10 min"),
    ONE_HOUR("1 hour"),
    TOMORROW("Tomorrow");

    fun until(nowMs: Long, rules: ReminderRules, zone: TimeZone): Long = when (this) {
        TEN_MINUTES -> nowMs + 10 * 60_000L
        ONE_HOUR -> nowMs + 60 * 60_000L
        TOMORROW -> Calendar.getInstance(zone).apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_MONTH, 1)
            setMinuteOfDay(rules.dateOnlyMinute)
        }.timeInMillis
    }
}

private fun Calendar.setMinuteOfDay(minutes: Int) {
    set(Calendar.HOUR_OF_DAY, minutes / 60)
    set(Calendar.MINUTE, minutes % 60)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}
