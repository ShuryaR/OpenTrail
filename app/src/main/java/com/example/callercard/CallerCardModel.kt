package com.example.callercard

import com.example.dashboard.Outcome
import com.example.util.PhoneNormalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class CardLastCall(val timestampMs: Long, val durationSeconds: Int, val outcome: Outcome)

/** An open task; [dueDate] is `yyyy-MM-dd` and may be blank. */
data class CardTask(val title: String, val dueDate: String)

/** What the card is built from. [kind] is "Lead", "Deal" or "Contact". */
data class CallerCardInput(
    val phone: String,
    val known: Boolean,
    val displayName: String = "",
    val company: String = "",
    val kind: String = "",
    val status: String = "",
    val dealValue: Double = 0.0,
    val currency: String = "",
    val lastCall: CardLastCall? = null,
    val lastNote: String = "",
    val nextTask: CardTask? = null,
    val owner: String = "",
    val docType: String = "",
    val docName: String = ""
)

enum class CardRowTone { NORMAL, WARNING, VALUE }

data class CardRow(val label: String, val text: String, val tone: CardRowTone = CardRowTone.NORMAL)

enum class CardAction { OPEN_RECORD, CREATE_LEAD }

data class CallerCardModel(
    val initials: String,
    val title: String,
    val subtitle: String,
    val chips: List<String>,
    val rows: List<CardRow>,
    val primary: CardAction?,
    /** The whole card as sentences, for TalkBack. */
    val spoken: String
)

private const val MAX_NOTE_CHARS = 90

fun buildCallerCard(
    input: CallerCardInput,
    nowMs: Long,
    zone: TimeZone = TimeZone.getDefault()
): CallerCardModel {
    if (!input.known) return unknownCard(input.phone)

    val rows = buildList {
        if (input.dealValue > 0.0) add(CardRow("Deal value", formatMoney(input.dealValue, input.currency), CardRowTone.VALUE))
        input.lastCall?.let { add(CardRow("Last call", lastCallText(it, nowMs, zone))) }
        input.lastNote.trim().takeIf { it.isNotEmpty() }?.let { add(CardRow("Last note", truncate(it))) }
        input.nextTask?.let { task ->
            val (text, tone) = taskText(task, nowMs, zone)
            add(CardRow("Next follow-up", text, tone))
        }
        input.owner.trim().takeIf { it.isNotEmpty() }?.let { add(CardRow("Owner", it)) }
    }
    val chips = listOf(input.kind, input.status).filter { it.isNotBlank() }
    val subtitle = input.company.ifBlank { shownNumber(input.phone) }
    val spoken = buildString {
        append(input.displayName.ifBlank { "Caller" })
        if (input.company.isNotBlank()) append(", ").append(input.company)
        append(". ")
        if (chips.isNotEmpty()) append(chips.joinToString(", ")).append(". ")
        rows.forEach { append(it.label).append(": ").append(it.text).append(". ") }
    }.trim()
    return CallerCardModel(
        initials = initialsOf(input.displayName),
        title = input.displayName.ifBlank { shownNumber(input.phone) },
        subtitle = subtitle,
        chips = chips,
        rows = rows,
        primary = CardAction.OPEN_RECORD,
        spoken = spoken
    )
}

private fun unknownCard(phone: String): CallerCardModel {
    if (phone.none { it.isDigit() }) {
        return CallerCardModel("?", "Unknown caller", "Number hidden", emptyList(), emptyList(), null, "Unknown caller. Number hidden.")
    }
    val shown = shownNumber(phone)
    val row = CardRow("", "No lead, deal or contact has this number.")
    return CallerCardModel(
        initials = "?",
        title = "New number",
        subtitle = shown,
        chips = listOf("Not in your CRM"),
        rows = listOf(row),
        primary = CardAction.CREATE_LEAD.takeIf { com.example.data.repository.CrmRepository.canCreateLeadFor(phone) },
        spoken = "New number $shown. Not in your CRM. ${row.text}"
    )
}

/** The number the way an agent reads it: `+91 98765 43210`. */
private fun shownNumber(phone: String): String = PhoneNormalizer.formatDisplay(PhoneNormalizer.toDialable(phone))

private fun initialsOf(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(2).uppercase(Locale.US)
        else -> "${words[0].first()}${words[1].first()}".uppercase(Locale.US)
    }
}

private fun truncate(text: String): String =
    if (text.length <= MAX_NOTE_CHARS) text else text.take(MAX_NOTE_CHARS) + "…"

private fun startOfDay(ms: Long, zone: TimeZone): Calendar = Calendar.getInstance(zone).apply {
    timeInMillis = ms
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}

/** Whole calendar days from [fromMs] to [toMs] (positive when [toMs] is later). */
private fun dayDiff(fromMs: Long, toMs: Long, zone: TimeZone): Int {
    val from = startOfDay(fromMs, zone)
    val to = startOfDay(toMs, zone)
    var days = 0
    while (from.before(to)) { from.add(Calendar.DAY_OF_YEAR, 1); days++ }
    while (from.after(to)) { from.add(Calendar.DAY_OF_YEAR, -1); days-- }
    return days
}

private fun lastCallText(call: CardLastCall, nowMs: Long, zone: TimeZone): String {
    val daysAgo = dayDiff(call.timestampMs, nowMs, zone)
    val clock = java.text.SimpleDateFormat("h:mm a", Locale.US).apply { timeZone = zone }.format(java.util.Date(call.timestampMs))
    val `when` = when {
        daysAgo <= 0 -> "Today $clock"
        daysAgo == 1 -> "Yesterday $clock"
        else -> "$daysAgo days ago"
    }
    val length = if (call.durationSeconds <= 0) "not answered"
    else "%02d:%02d".format(call.durationSeconds / 60, call.durationSeconds % 60)
    return listOfNotNull(`when`, length, call.outcome.label.takeIf { call.outcome != Outcome.NONE }).joinToString(", ")
}

private fun taskText(task: CardTask, nowMs: Long, zone: TimeZone): Pair<String, CardRowTone> {
    val due = task.dueDate.trim()
    val parts = due.split("-")
    if (parts.size < 3) return task.title to CardRowTone.NORMAL
    val dueMs = runCatching {
        Calendar.getInstance(zone).apply {
            clear()
            set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].take(2).toInt())
        }.timeInMillis
    }.getOrNull() ?: return task.title to CardRowTone.NORMAL
    val days = dayDiff(nowMs, dueMs, zone) // positive when due in the future
    return when {
        days < 0 -> "${task.title}, overdue ${-days} ${if (-days == 1) "day" else "days"}" to CardRowTone.WARNING
        days == 0 -> "${task.title}, due today" to CardRowTone.NORMAL
        days == 1 -> "${task.title}, due tomorrow" to CardRowTone.NORMAL
        else -> "${task.title}, due in $days days" to CardRowTone.NORMAL
    }
}

/** `₹1,20,000` for INR (Indian digit grouping), `USD 1,200` for other currencies, bare digits without one. */
fun formatMoney(value: Double, currency: String): String {
    val code = currency.trim().uppercase(Locale.US)
    val whole = Math.round(value)
    val digits = if (code == "INR" || code.isEmpty()) indianGrouping(whole) else "%,d".format(Locale.US, whole)
    return when (code) {
        "INR" -> "₹$digits"
        "" -> digits
        else -> "$code $digits"
    }
}

private fun indianGrouping(n: Long): String {
    val s = kotlin.math.abs(n).toString()
    val grouped = if (s.length <= 3) s else {
        val head = s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
        "$head,${s.takeLast(3)}"
    }
    return if (n < 0) "-$grouped" else grouped
}
