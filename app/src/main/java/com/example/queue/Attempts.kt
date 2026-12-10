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

fun attemptLabel(info: AttemptInfo): String = when {
    info.overLimit -> "${info.count} attempts made · consider Nurture or Not Connected"
    info.suggestDayPart != null -> "Attempt ${info.count + 1} of $MAX_ATTEMPTS · try this ${info.suggestDayPart.word}"
    else -> "Attempt ${info.count + 1} of $MAX_ATTEMPTS"
}
