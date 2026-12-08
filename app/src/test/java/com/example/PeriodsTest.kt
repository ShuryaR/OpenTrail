package com.example

import com.example.dashboard.DashboardPeriod
import com.example.dashboard.goalTarget
import com.example.dashboard.periodWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class PeriodsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val tz = TimeZone.getTimeZone(zone)
    private fun ms(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    @Test fun todayVsYesterdaySameTime() {
        val w = periodWindows(DashboardPeriod.TODAY, ms(2026, 12, 8, 15), tz)
        assertEquals(ms(2026, 12, 8), w.current.startMs)
        assertEquals(ms(2026, 12, 8, 15), w.current.endMs)
        assertEquals(ms(2026, 12, 7), w.previous.startMs)
        assertEquals(ms(2026, 12, 7, 15), w.previous.endMs)
    }

    @Test fun weekStartsMonday() {
        val w = periodWindows(DashboardPeriod.WEEK, ms(2026, 12, 9, 10), tz) // Wednesday
        assertEquals(ms(2026, 12, 7), w.current.startMs)
        assertEquals(ms(2026, 11, 30), w.previous.startMs)
        assertEquals(ms(2026, 12, 2, 10), w.previous.endMs)
    }

    @Test fun sundayBelongsToWeekEndingThatSunday() {
        val w = periodWindows(DashboardPeriod.WEEK, ms(2026, 12, 13, 20), tz) // Sunday
        assertEquals(ms(2026, 12, 7), w.current.startMs)
    }

    @Test fun monthStartAndPreviousSamePoint() {
        val w = periodWindows(DashboardPeriod.MONTH, ms(2026, 12, 8, 9), tz)
        assertEquals(ms(2026, 12, 1), w.current.startMs)
        assertEquals(ms(2026, 11, 1), w.previous.startMs)
        assertEquals(ms(2026, 11, 8, 9), w.previous.endMs)
    }

    @Test fun day31ClampsToPreviousMonthEnd() {
        val w = periodWindows(DashboardPeriod.MONTH, ms(2026, 3, 31, 10), tz)
        assertEquals(ms(2026, 2, 1), w.previous.startMs)
        assertEquals(ms(2026, 3, 1), w.previous.endMs) // end of February, not into March
    }

    @Test fun firstInstantOfPeriodHasEmptyCurrent() {
        val now = ms(2026, 12, 8)
        val w = periodWindows(DashboardPeriod.TODAY, now, tz)
        assertTrue(!w.current.contains(now))
        assertEquals(w.current.startMs, w.current.endMs)
    }

    @Test fun containsIsStartInclusiveEndExclusive() {
        val w = periodWindows(DashboardPeriod.TODAY, ms(2026, 12, 8, 15), tz)
        assertTrue(w.current.contains(w.current.startMs))
        assertTrue(!w.current.contains(w.current.endMs))
    }

    @Test fun goalTargetScalesWithDaysElapsed() {
        assertEquals(50, goalTarget(DashboardPeriod.TODAY, 50, ms(2026, 12, 8, 15), tz))
        assertEquals(150, goalTarget(DashboardPeriod.WEEK, 50, ms(2026, 12, 9, 10), tz))   // Mon, Tue, Wed
        assertEquals(400, goalTarget(DashboardPeriod.MONTH, 50, ms(2026, 12, 8, 9), tz))   // 8 days so far
        assertEquals(50, goalTarget(DashboardPeriod.MONTH, 50, ms(2026, 12, 1), tz))       // first instant counts day one
    }
}
