package com.example

import com.example.dashboard.CallKindCounts
import com.example.dashboard.KindedCall
import com.example.dashboard.classifyCalls
import com.example.dashboard.contactKeyOf
import org.junit.Assert.assertEquals
import org.junit.Test

class CallKindsTest {
    private fun c(id: String, ts: Long, key: String) = KindedCall(id, ts, key)

    @Test fun theFirstCallToAContactIsNewAndLaterOnesAreFollowUps() {
        val all = listOf(c("1", 100, "9876543210"), c("2", 200, "9876543210"), c("3", 300, "9876543210"))
        assertEquals(CallKindCounts(newCalls = 1, followUps = 2), classifyCalls(all, all))
    }

    @Test fun anEarlierCallOutsideTheCountedSetMakesTheCountedOneAFollowUp() {
        val history = listOf(c("old", 10, "9876543210"), c("today", 500, "9876543210"))
        assertEquals(CallKindCounts(newCalls = 0, followUps = 1), classifyCalls(history, listOf(history[1])))
    }

    @Test fun differentContactsAreEachNew() {
        val all = listOf(c("1", 100, "9876543210"), c("2", 200, "9123456780"))
        assertEquals(CallKindCounts(2, 0), classifyCalls(all, all))
    }

    @Test fun aCallWithNoContactKeyCountsAsNew() {
        val all = listOf(c("1", 100, ""), c("2", 200, ""))
        assertEquals(CallKindCounts(2, 0), classifyCalls(all, all))
    }

    @Test fun theSameNumberWrittenTwoWaysIsOneContact() {
        assertEquals("9876543210", contactKeyOf("+91 98765 43210", null))
        assertEquals("9876543210", contactKeyOf("09876543210", null))
        assertEquals("9876543210", contactKeyOf("9876543210", null))
    }

    @Test fun aRecordLinkIsUsedWhenThereIsNoNumber() {
        assertEquals("CRM-LEAD-1", contactKeyOf("", " CRM-LEAD-1 "))
        assertEquals("", contactKeyOf(null, null))
    }

    @Test fun tooShortToBeANumberFallsBackToTheLink() {
        assertEquals("L-9", contactKeyOf("121", "L-9"))
    }

    @Test fun callsAtTheSameInstantAreOrderedById() {
        val all = listOf(c("b", 100, "9876543210"), c("a", 100, "9876543210"))
        assertEquals(CallKindCounts(1, 1), classifyCalls(all, all))
    }

    @Test fun duplicateIdsAreCountedOnce() {
        val all = listOf(c("1", 100, "9876543210"), c("1", 100, "9876543210"))
        assertEquals(CallKindCounts(1, 0), classifyCalls(all, all))
    }

    @Test fun nothingCountedGivesZeroes() {
        assertEquals(CallKindCounts(0, 0), classifyCalls(emptyList(), emptyList()))
    }
}
