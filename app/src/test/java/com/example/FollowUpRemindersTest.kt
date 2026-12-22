package com.example

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.LeadEntity
import com.example.data.local.TaskEntity
import com.example.reminders.FollowUpReminders
import com.example.reminders.REPEAT_AFTER_MS
import com.example.reminders.ReminderRules
import com.example.reminders.Snooze
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** From the tasks on the phone to the Android alarm. A plain Application, so the app's own reminders do not interfere. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class FollowUpRemindersTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val signedIn = MutableStateFlow(true)
    private var now = at("2026-03-10 09:45")
    private lateinit var db: AppDatabase
    private lateinit var reminders: FollowUpReminders

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        reminders = FollowUpReminders(context, db, signedIn, MutableStateFlow(ReminderRules()), now = { now })
    }

    @After fun tearDown() = db.close()

    private fun at(text: String): Long = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).parse(text)!!.time

    private fun alarmAt(): Long? =
        shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms.singleOrNull()?.triggerAtMs

    private suspend fun addTask(name: String, due: String, title: String = "Follow-up Call: $name") = db.taskDao().upsert(
        TaskEntity(
            name = name, title = title, description = "", status = "Todo", priority = "Medium", dueDate = due,
            referenceDoctype = "CRM Lead", referenceDocname = "L1", contactName = "", phone = "", normalizedPhone = "",
            isCompleted = false
        )
    )

    @Test fun ringsTogetherWithNamesThenOnceMore() = runBlocking<Unit> {
        db.leadDao().upsertAll(listOf(lead()))
        addTask("T1", "2026-03-10 11:00:00")
        addTask("T2", "2026-03-10 11:00:00")
        addTask("T3", "2026-03-10 16:00:00")
        reminders.reschedule()
        assertEquals(at("2026-03-10 11:00"), alarmAt())

        now = at("2026-03-10 11:00")
        val due = reminders.takeDue()
        assertEquals(setOf("T1", "T2"), due.map { it.task }.toSet())
        assertEquals("Anu", due.first().who)
        assertEquals("9000000001", due.first().phone)
        assertEquals(now + REPEAT_AFTER_MS, alarmAt())

        now += REPEAT_AFTER_MS
        assertEquals(2, reminders.takeDue().size)
        assertEquals(at("2026-03-10 16:00"), alarmAt())
    }

    @Test fun snoozeAndHandledMoveTheAlarm() = runBlocking<Unit> {
        addTask("T1", "2026-03-10 11:00:00")
        now = at("2026-03-10 11:00")
        reminders.takeDue()
        reminders.snooze(listOf("T1"), Snooze.ONE_HOUR)
        assertEquals(at("2026-03-10 12:00"), alarmAt())
        reminders.handled(listOf("T1"))
        assertNull(alarmAt())
    }

    @Test fun aCallInProgressPutsItOff() = runBlocking<Unit> {
        addTask("T1", "2026-03-10 11:00:00")
        now = at("2026-03-10 11:00")
        reminders.postpone(120_000L)
        assertEquals(now + 120_000L, alarmAt())
    }

    @Test fun completingMovingOrSigningOutCancels() = runBlocking<Unit> {
        addTask("T1", "2026-03-10 11:00:00")
        reminders.reschedule()
        addTask("T1", "2026-03-10 14:00:00")
        reminders.reschedule()
        assertEquals(at("2026-03-10 14:00"), alarmAt())
        db.taskDao().updateCompletion("T1", true, "Done")
        reminders.reschedule()
        assertNull(alarmAt())
        addTask("T1", "2026-03-10 14:00:00")
        signedIn.value = false
        reminders.reschedule()
        assertNull(alarmAt())
    }

    private fun lead() = LeadEntity(
        name = "L1", leadName = "Anu", organization = "", status = "New", email = "", phone = "", mobileNo = "9000000001",
        normalizedPhone = "9000000001", source = "", lastNote = "", modified = ""
    )
}
