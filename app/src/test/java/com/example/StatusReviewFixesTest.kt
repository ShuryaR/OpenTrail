package com.example

import com.example.callercard.parseNoteContent
import com.example.dashboard.BUILT_IN_LEAD_STATUSES
import com.example.dashboard.decodePendingStatuses
import com.example.dashboard.encodePendingStatuses
import com.example.dashboard.statusPreTicked
import com.example.dashboard.wrapUpChips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusReviewFixesTest {
    private val o = BUILT_IN_LEAD_STATUSES

    // I2: a no-answer call must not pull a good lead backwards by default
    @Test fun moveForwardIsPreTicked() {
        assertTrue(statusPreTicked("New", "Connected", o))
        assertTrue(statusPreTicked("Attempting Contact", "Connected", o))
        assertTrue(statusPreTicked("Connected", "Warm", o))
        assertTrue(statusPreTicked("Connected", "Qualified", o))
    }

    @Test fun moveBackwardIsNotPreTicked() {
        assertFalse(statusPreTicked("Warm", "Connected", o))
        assertFalse(statusPreTicked("Connected", "Not Connected", o))
        assertFalse(statusPreTicked("Warm", "Attempting Contact", o))
    }

    @Test fun aWonOrLostLeadIsNeverMovedByDefault() {
        assertFalse(statusPreTicked("Qualified", "Not Connected", o))
        assertFalse(statusPreTicked("Qualified", "Disqualified", o))
        assertFalse(statusPreTicked("Disqualified", "Connected", o))
    }

    @Test fun aLeadWithNoKnownStatusIsMovedByDefault() {
        assertTrue(statusPreTicked(null, "Connected", o))
        assertTrue(statusPreTicked("Contacted", "Connected", o)) // a status the CRM does not have
    }

    // I3: an old disposition must stay visible and clearable
    @Test fun anOldLabelIsShownAsAnExtraSelectedChip() {
        val chips = wrapUpChips(o, "Busy")
        assertEquals("Busy", chips.last()); assertTrue("Warm" in chips)
    }

    @Test fun aCrmStatusIsNotDuplicated() {
        assertEquals(1, wrapUpChips(o, "warm").count { it.equals("Warm", ignoreCase = true) })
        assertEquals(wrapUpChips(o, null), wrapUpChips(o, "  "))
    }

    @Test fun theRawCrmStatusSurvivesReadingTheNoteBack() {
        assertEquals("Warm", parseNoteContent("Warm", "[Warm] asked for demo").label)
        assertEquals("Interested", parseNoteContent("Interested", "[Interested] x").label)
        assertEquals("Warm", parseNoteContent(null, "[Warm] asked").label)
        assertEquals("", parseNoteContent("Updates", "plain").label)
        assertEquals("asked for demo", parseNoteContent("Warm", "[Warm] asked for demo").text)
    }

    // I1: a status that could not be sent is kept and sent on the next sync
    @Test fun pendingStatusesRoundTrip() {
        val m = mapOf("CRM-LEAD-1" to "Warm", "CRM-LEAD-2" to "Maybe - ICP Less Indent")
        assertEquals(m, decodePendingStatuses(encodePendingStatuses(m)))
    }

    @Test fun aDamagedPendingListGivesNothing() {
        assertEquals(emptyMap<String, String>(), decodePendingStatuses("garbage"))
        assertEquals(emptyMap<String, String>(), decodePendingStatuses(null))
    }
}
