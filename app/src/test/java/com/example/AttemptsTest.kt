package com.example

import com.example.queue.AttemptCall
import com.example.queue.DayPart
import com.example.queue.attemptTimesSinceConversation
import com.example.queue.MAX_ATTEMPTS
import com.example.queue.attemptInfo
import com.example.queue.attemptLabel
import com.example.queue.dayPartOf
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttemptsTest {
    private val zone = TimeZone.getTimeZone("Asia/Kolkata")
    private fun at(h: Int, m: Int = 0, day: Int = 10) =
        Calendar.getInstance(zone).apply { clear(); set(2026, 11, day, h, m) }.timeInMillis

    @Test fun dayPartBoundaries() {
        assertEquals(DayPart.MORNING, dayPartOf(at(0), zone)); assertEquals(DayPart.MORNING, dayPartOf(at(11, 59), zone))
        assertEquals(DayPart.AFTERNOON, dayPartOf(at(12), zone)); assertEquals(DayPart.AFTERNOON, dayPartOf(at(16, 59), zone))
        assertEquals(DayPart.EVENING, dayPartOf(at(17), zone)); assertEquals(DayPart.EVENING, dayPartOf(at(23, 59), zone))
    }

    @Test fun noAttemptsMeansNoSuggestion() {
        val i = attemptInfo(emptyList(), zone)
        assertEquals(0, i.count); assertNull(i.lastDayPart); assertNull(i.suggestDayPart); assertFalse(i.overLimit)
    }

    @Test fun suggestsADifferentPartThanTheLastAttempt() {
        assertEquals(DayPart.AFTERNOON, attemptInfo(listOf(at(10)), zone).suggestDayPart)
        assertEquals(DayPart.MORNING, attemptInfo(listOf(at(14)), zone).suggestDayPart)
        assertEquals(DayPart.MORNING, attemptInfo(listOf(at(18)), zone).suggestDayPart)
    }

    @Test fun usesTheLatestAttemptNotTheListOrder() {
        val i = attemptInfo(listOf(at(15, day = 10), at(10, day = 9)), zone)
        assertEquals(DayPart.AFTERNOON, i.lastDayPart); assertEquals(2, i.count)
    }

    @Test fun overLimitAtTheCap() {
        assertFalse(attemptInfo(List(MAX_ATTEMPTS - 1) { at(10, day = it + 1) }, zone).overLimit)
        assertTrue(attemptInfo(List(MAX_ATTEMPTS) { at(10, day = it + 1) }, zone).overLimit)
    }

    @Test fun theLabelReadsNaturally() {
        assertEquals("Attempt 3 of $MAX_ATTEMPTS · try this afternoon", attemptLabel(attemptInfo(listOf(at(10, day = 1), at(10, day = 2)), zone)))
        assertEquals("Attempt 1 of $MAX_ATTEMPTS", attemptLabel(attemptInfo(emptyList(), zone)))
        assertEquals("$MAX_ATTEMPTS attempts made · consider Nurture or Not Connected", attemptLabel(attemptInfo(List(MAX_ATTEMPTS) { at(10, day = it + 1) }, zone)))
    }

    @Test fun onlyMissedAttemptsSinceTheLastConversationCount() {
        val calls = listOf(AttemptCall(1, false), AttemptCall(2, true), AttemptCall(3, false), AttemptCall(4, false))
        assertEquals(listOf(3L, 4L), attemptTimesSinceConversation(calls))
    }

    @Test fun aConnectedLatestCallResetsTheCount() {
        assertEquals(emptyList<Long>(), attemptTimesSinceConversation(listOf(AttemptCall(1, false), AttemptCall(2, false), AttemptCall(3, true))))
        assertEquals(listOf(1L, 2L), attemptTimesSinceConversation(listOf(AttemptCall(2, false), AttemptCall(1, false))))
    }

    @Test fun theSuggestionRollsToTomorrowWhenThatPartOfTheDayHasPassed() {
        val info = attemptInfo(listOf(at(10)), zone) // suggests afternoon
        assertEquals("Attempt 2 of $MAX_ATTEMPTS · try this afternoon", attemptLabel(info, DayPart.MORNING))
        assertEquals("Attempt 2 of $MAX_ATTEMPTS · try tomorrow afternoon", attemptLabel(info, DayPart.EVENING))
    }
}
