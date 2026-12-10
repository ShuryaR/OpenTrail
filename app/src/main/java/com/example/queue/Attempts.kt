package com.example.queue

import java.util.Calendar
import java.util.TimeZone

/** Calls to one lead stop being useful after this many; the wrap-up then suggests Nurture or Not Connected. */
const val MAX_ATTEMPTS = 5

enum class DayPart(val word: String) { MORNING("morning"), AFTERNOON("afternoon"), EVENING("evening") }

data class AttemptInfo(val count: Int, val lastDayPart: DayPart?, val suggestDayPart: DayPart?, val overLimit: Boolean)

fun dayPartOf(ms: Long, zone: TimeZone): DayPart {
    val hour = Calendar.getInstance(zone).apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)
    return when {
        hour < 12 -> DayPart.MORNING
        hour < 17 -> DayPart.AFTERNOON
        else -> DayPart.EVENING
    }
}

/** The outgoing attempts so far to one lead, and a time of day different from the last try for the next one. */
fun attemptInfo(outgoingTimesMs: List<Long>, zone: TimeZone): AttemptInfo {
    val last = outgoingTimesMs.maxOrNull()?.let { dayPartOf(it, zone) }
    val suggest = when (last) {
        null -> null
        DayPart.MORNING -> DayPart.AFTERNOON
        else -> DayPart.MORNING
    }
    return AttemptInfo(outgoingTimesMs.size, last, suggest, outgoingTimesMs.size >= MAX_ATTEMPTS)
}

/** One outgoing call to a lead: when, and whether it reached the person. */
data class AttemptCall(val timestampMs: Long, val connected: Boolean)

/**
 * The missed attempts since the last conversation, oldest first. A conversation starts the count again, so a lead
 * that is being talked to is never told it has had too many tries.
 */
fun attemptTimesSinceConversation(calls: List<AttemptCall>): List<Long> {
    val sorted = calls.sortedBy { it.timestampMs }
    val lastConversation = sorted.indexOfLast { it.connected }
    return sorted.drop(lastConversation + 1).map { it.timestampMs }
}

/** [nowPart] is the part of the day it is now; a suggestion that has already passed today reads "tomorrow". */
fun attemptLabel(info: AttemptInfo, nowPart: DayPart? = null): String = when {
    info.overLimit -> "${info.count} attempts made · consider Nurture or Not Connected"
    info.suggestDayPart != null -> {
        val passed = nowPart != null && info.suggestDayPart.ordinal <= nowPart.ordinal
        "Attempt ${info.count + 1} of $MAX_ATTEMPTS · try ${if (passed) "tomorrow" else "this"} ${info.suggestDayPart.word}"
    }
    else -> "Attempt ${info.count + 1} of $MAX_ATTEMPTS"
}
