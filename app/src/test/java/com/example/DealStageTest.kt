package com.example

import com.example.dashboard.BUILT_IN_DEAL_STAGES
import com.example.dashboard.dealStageChange
import com.example.dashboard.decodePendingStatuses
import com.example.dashboard.encodePendingStatuses
import com.example.dashboard.pendingKeyForDeal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.example.dashboard.dropPendingOn
import com.example.dashboard.settlePending
import org.junit.Test

class DealStageTest {
    private val o = BUILT_IN_DEAL_STAGES

    @Test fun theBuiltInListIsTheCrmsNineInOrder() {
        assertEquals(
            listOf("Meeting to Book", "Discovery Done", "Demo / Process Audit", "Proposal Sent", "Negotiation", "Ready to Close", "Won", "Stalled", "Lost"),
            o.sortedBy { it.position }.map { it.name }
        )
    }

    @Test fun aChosenDifferentStageIsSent() {
        assertEquals("Proposal Sent", dealStageChange("Proposal Sent", true, "Demo / Process Audit", true, o))
        assertEquals("Won", dealStageChange(" won ", true, "Ready to Close", true, o))
    }

    @Test fun nothingIsSentWithoutADealOrChoiceOrChange() {
        assertNull(dealStageChange("Won", false, "Negotiation", true, o))
        assertNull(dealStageChange(null, true, "Negotiation", true, o))
        assertNull(dealStageChange("Won", true, "Won", true, o))
        assertNull(dealStageChange("Won", true, "Negotiation", false, o))
    }

    @Test fun aStageTheCrmDoesNotHaveIsNeverSent() {
        assertNull(dealStageChange("Qualification", true, "Negotiation", true, o))
    }

    @Test fun aPendingDealStageIsKeptApartFromALeadWithTheSameName() {
        val m = mapOf(pendingKeyForDeal("CRM-DEAL-1") to "Won", "CRM-LEAD-1" to "Warm")
        assertEquals(m, decodePendingStatuses(encodePendingStatuses(m)))
        assertEquals("deal:CRM-DEAL-1", pendingKeyForDeal("CRM-DEAL-1"))
    }

    @Test fun onlyValidationErrorsDropAQueuedStage() {
        listOf(400, 409, 417, 422).forEach { assertTrue("$it", dropPendingOn(it)) }
        listOf(401, 403, 429, 500, 502, 503).forEach { assertFalse("$it", dropPendingOn(it)) }
    }

    @Test fun settlingKeepsAnEntryAddedWhileTheFlushWasRunning() {
        val current = mapOf("a" to "Warm", "new" to "Connected")      // "new" was saved during the flush
        val settled = settlePending(current, resolved = setOf("a"), stillWaiting = mapOf("b" to "Won"))
        assertEquals(mapOf("new" to "Connected", "b" to "Won"), settled)
    }
}
