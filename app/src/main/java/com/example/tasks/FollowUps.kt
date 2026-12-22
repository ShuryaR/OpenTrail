package com.example.tasks

import com.example.data.local.TaskEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class TaskKind { CALL, OTHER }

private val LEADING_COUNTER = Regex("^\\d+\\s*/\\s*\\d+\\s*")
private val CALL_TITLE = Regex("^(cb|fu|f/u|call|callback|call back|follow[- ]?up)\\b", RegexOption.IGNORE_CASE)

/** Agents type their own task titles ("CB", "1/3 CB", "WM", "mail"); the app writes "Follow-up Call: name". */
fun taskKind(title: String): TaskKind =
    if (CALL_TITLE.containsMatchIn(title.trim().replace(LEADING_COUNTER, ""))) TaskKind.CALL else TaskKind.OTHER

/** Open tasks that are due today or already late, split into calls to make and everything else. */
data class DueToday(val calls: List<TaskEntity>, val other: List<TaskEntity>, val overdue: Int)

private val CLOSED = setOf("done", "canceled", "cancelled")

fun TaskEntity.isOpen(): Boolean = !isCompleted && status.trim().lowercase() !in CLOSED

/**
 * The follow-ups for the phone's current day. A task with no due date, or due after today (including a mistyped
 * year), is left out; a finished or canceled one too. [overdue] counts the ones due before today.
 */
fun dueToday(tasks: List<TaskEntity>, nowMs: Long, zone: TimeZone): DueToday {
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(Date(nowMs))
    val due = tasks.filter { t ->
        val day = t.dueDate.trim().take(10)
        t.isOpen() && day.length == 10 && day <= today
    }.sortedWith(compareBy({ it.dueDate.trim() }, { it.title }))
    val overdue = due.count { it.dueDate.trim().take(10) < today }
    val (calls, other) = due.partition { taskKind(it.title) == TaskKind.CALL }
    return DueToday(calls, other, overdue)
}
