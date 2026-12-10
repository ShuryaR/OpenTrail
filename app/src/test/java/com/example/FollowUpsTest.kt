package com.example

import com.example.data.local.TaskEntity
import com.example.tasks.TaskKind
import com.example.tasks.dueToday
import com.example.tasks.taskKind
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class FollowUpsTest {
    private val ist = TimeZone.getTimeZone("Asia/Kolkata")
    private val utc = TimeZone.getTimeZone("UTC")

    private fun t(name: String, title: String, due: String, status: String = "Todo", done: Boolean = false) = TaskEntity(
        name = name, title = title, description = "", status = status, priority = "Medium", dueDate = due,
        referenceDoctype = "CRM Lead", referenceDocname = "L-$name", contactName = "", phone = "", normalizedPhone = "", isCompleted = done
    )

    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, zone: TimeZone): Long =
        Calendar.getInstance(zone).apply { clear(); set(y, mo - 1, d, h, mi) }.timeInMillis

    @Test fun titlesFromTheLiveCrmAreClassified() {
        listOf("CB", "cb", "1/3 CB", "Call back", "callback", "Follow-up Call: Anu", "Followup call", "FU", "Call Anu about pricing")
            .forEach { assertEquals(it, TaskKind.CALL, taskKind(it)) }
        listOf("WM", "mail", "next mail", "mail ", "Send brochure", "", "Callum's invoice")
            .forEach { assertEquals(it, TaskKind.OTHER, taskKind(it)) }
    }

    @Test fun keepsDueTodayAndOverdueAndDropsTheRest() {
        val now = at(2026, 12, 10, 12, 0, ist)
        val tasks = listOf(
            t("today", "CB", "2026-12-10 00:00:00"),
            t("late", "CB", "2026-12-08 00:00:00"),
            t("tomorrow", "CB", "2026-12-11 00:00:00"),
            t("typo2028", "CB", "2028-12-11 00:00:00"),
            t("nodate", "CB", ""),
            t("done", "CB", "2026-12-10 00:00:00", status = "Done", done = true),
            t("canceled", "CB", "2026-12-10 00:00:00", status = "Canceled"),
            t("backlog", "WM", "2026-12-10 00:00:00", status = "Backlog"),
            t("progress", "mail", "2026-12-09", status = "In Progress")
        )
        val r = dueToday(tasks, now, ist)
        assertEquals(listOf("late", "today"), r.calls.map { it.name })
        assertEquals(listOf("progress", "backlog"), r.other.map { it.name })
        assertEquals(2, r.overdue)
    }

    @Test fun aTaskDueLateTodayStillCounts() {
        val r = dueToday(listOf(t("a", "CB", "2026-12-10 23:59:00")), at(2026, 12, 10, 0, 5, ist), ist)
        assertEquals(1, r.calls.size); assertEquals(0, r.overdue)
    }

    @Test fun theZoneDecidesWhichDayIsToday() {
        // 2026-12-10 22:00 UTC is already 2026-12-11 03:30 in India.
        val now = at(2026, 12, 10, 22, 0, utc)
        val tasks = listOf(t("a", "CB", "2026-12-11 00:00:00"))
        assertEquals(1, dueToday(tasks, now, ist).calls.size)
        assertEquals(0, dueToday(tasks, now, utc).calls.size)
    }

    @Test fun nothingDueGivesEmptyLists() {
        val r = dueToday(emptyList(), 0L, utc)
        assertEquals(0, r.calls.size + r.other.size + r.overdue)
    }
}
