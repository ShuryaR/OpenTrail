package com.example.dashboard

import java.util.Calendar
import java.util.TimeZone

enum class DashboardPeriod(val label: String) {
    TODAY("Today"),
    WEEK("This week"),
    MONTH("This month")
}

/** A span of time, start inclusive and end exclusive. */
data class MillisRange(val startMs: Long, val endMs: Long) {
    fun contains(ms: Long): Boolean = ms >= startMs && ms < endMs
}

data class PeriodWindows(val current: MillisRange, val previous: MillisRange)

/**
 * The period so far, and the previous period up to the same elapsed point (yesterday up to this
 * time, last week up to this weekday and time, last month up to this day and time). The previous
 * window never runs past the end of the previous period, so day 31 against a 28-day month is clamped.
 * Uses java.util.Calendar because the app supports Android 7 (API 24), which lacks java.time.
 */
fun periodWindows(
    period: DashboardPeriod,
    nowMs: Long,
    zone: TimeZone = TimeZone.getDefault()
): PeriodWindows {
    fun startOfDay(ms: Long) = Calendar.getInstance(zone).apply {
        timeInMillis = ms
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }

    val start = startOfDay(nowMs)
    when (period) {
        DashboardPeriod.TODAY -> Unit
        DashboardPeriod.WEEK -> {
            // Monday is day 0. Calendar numbers Sunday as 1, so Sunday is six days after Monday.
            val sinceMonday = (start.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
            start.add(Calendar.DAY_OF_YEAR, -sinceMonday)
        }
        DashboardPeriod.MONTH -> start.set(Calendar.DAY_OF_MONTH, 1)
    }
    val previousStart = (start.clone() as Calendar).apply {
        when (period) {
            DashboardPeriod.TODAY -> add(Calendar.DAY_OF_YEAR, -1)
            DashboardPeriod.WEEK -> add(Calendar.DAY_OF_YEAR, -7)
            DashboardPeriod.MONTH -> add(Calendar.MONTH, -1)
        }
    }
    val startMs = start.timeInMillis
    val previousStartMs = previousStart.timeInMillis
    val elapsed = (nowMs - startMs).coerceAtLeast(0L)
    return PeriodWindows(
        current = MillisRange(startMs, startMs + elapsed),
        previous = MillisRange(previousStartMs, minOf(previousStartMs + elapsed, startMs))
    )
}

/**
 * The conversations target for the period so far: the daily goal times the calendar days elapsed,
 * counting the current day. Today's target is just the daily goal.
 */
fun goalTarget(period: DashboardPeriod, dailyGoal: Int, nowMs: Long, zone: TimeZone = TimeZone.getDefault()): Int {
    val current = periodWindows(period, nowMs, zone).current
    val day = Calendar.getInstance(zone).apply { timeInMillis = current.startMs }
    var days = 1
    while (true) {
        day.add(Calendar.DAY_OF_YEAR, 1)
        if (day.timeInMillis < current.endMs) days++ else break
    }
    return dailyGoal * days
}
