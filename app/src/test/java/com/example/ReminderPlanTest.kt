package com.example

import com.example.data.local.TaskEntity
import com.example.reminders.MAX_RINGS
import com.example.reminders.REPEAT_AFTER_MS
import com.example.reminders.ReminderRules
import com.example.reminders.RingState
import com.example.reminders.Snooze
import com.example.reminders.nextRingAt
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderPlanTest {
    private val zone = TimeZone.getTimeZone("Asia/Kolkata")
    private val rules = ReminderRules()

    private fun at(text: String): Long =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).apply { timeZone = zone }.parse(text)!!.time

    private fun task(due: String, title: String = "Follow-up Call: A", status: String = "Todo") = TaskEntity(
        name = "T1", title = title, description = "", status = status, priority = "Medium", dueDate = due,
        referenceDoctype = "", referenceDocname = "", contactName = "", phone = "", normalizedPhone = "",
        isCompleted = status == "Done"
    )

    private fun ring(task: TaskEntity, now: String, state: RingState? = null, rules: ReminderRules = this.rules) =
        nextRingAt(task, state, rules, at(now), zone)

    @Test fun ringsAtTheTimeOnTheTask() {
        assertEquals(at("2026-03-10 15:30"), ring(task("2026-03-10 15:30:00.000000"), "2026-03-10 09:40"))
    }

    @Test fun aDateWithoutATimeRingsAtTen() {
        assertEquals(at("2026-03-10 10:00"), ring(task("2026-03-10"), "2026-03-09 12:00"))
        assertEquals(at("2026-03-10 10:00"), ring(task("2026-03-10 00:00:00"), "2026-03-09 12:00"))
    }

    @Test fun waitsForWorkingHours() {
        assertEquals(at("2026-03-10 09:30"), ring(task("2026-03-10 07:00:00"), "2026-03-09 12:00"))
        assertEquals(at("2026-03-11 09:30"), ring(task("2026-03-10 20:00:00"), "2026-03-10 12:00"))
        assertEquals(at("2026-03-11 09:30"), ring(task("2026-03-10 19:00:00"), "2026-03-10 12:00"))
    }

    @Test fun aLateOneRingsNowButABacklogDoesNot() {
        assertEquals(at("2026-03-10 12:00"), ring(task("2026-03-10 11:00:00"), "2026-03-10 12:00"))
        assertNull(ring(task("2026-03-08 11:00:00"), "2026-03-10 12:00"))
    }

    @Test fun otherTasksNotifyOnce() {
        val other = task("2026-03-10 15:30:00", title = "Send the brochure")
        assertEquals(at("2026-03-10 15:30"), ring(other, "2026-03-10 09:40"))
        assertNull(ring(other, "2026-03-10 15:31", RingState(other.dueDate, rings = 1, lastRungMs = at("2026-03-10 15:30"))))
    }

    @Test fun onlyOpenTasksWithADateRing() {
        val due = "2026-03-10 15:30:00"
        assertNull(ring(task(due, status = "Done"), "2026-03-10 09:40"))
        assertNull(ring(task(due, status = "Canceled"), "2026-03-10 09:40"))
        assertNull(ring(task(due), "2026-03-10 09:40", rules = rules.copy(enabled = false)))
        assertNull(ring(task(""), "2026-03-10 09:40"))
        assertNull(ring(task("2026-13-45"), "2026-03-10 09:40"))
    }

    @Test fun ringsOnceMoreThenStops() {
        val due = "2026-03-10 11:00:00"
        val first = RingState(due, rings = 1, lastRungMs = at("2026-03-10 11:00"))
        assertEquals(at("2026-03-10 11:00") + REPEAT_AFTER_MS, ring(task(due), "2026-03-10 11:01", first))
        assertNull(ring(task(due), "2026-03-10 11:20", first.copy(rings = MAX_RINGS)))
    }

    @Test fun aMovedTaskRingsAgain() {
        val old = RingState("2026-03-10 11:00:00", rings = MAX_RINGS, lastRungMs = at("2026-03-10 11:15"))
        assertEquals(at("2026-03-12 11:00"), ring(task("2026-03-12 11:00:00"), "2026-03-10 12:00", old))
    }

    @Test fun snoozeReplacesTheDueTime() {
        val due = "2026-03-10 11:00:00"
        val until = Snooze.ONE_HOUR.until(at("2026-03-10 11:00"), rules, zone)
        assertEquals(at("2026-03-10 12:00"), ring(task(due), "2026-03-10 11:01", RingState(due, snoozedUntilMs = until)))
        assertEquals(at("2026-03-11 10:00"), Snooze.TOMORROW.until(at("2026-03-10 18:00"), rules, zone))
    }

    @Test fun badWorkingHoursNeverHideAReminder() {
        val odd = rules.copy(startMinute = 600, endMinute = 600)
        assertEquals(at("2026-03-10 22:00"), ring(task("2026-03-10 22:00:00"), "2026-03-10 12:00", rules = odd))
    }
}
