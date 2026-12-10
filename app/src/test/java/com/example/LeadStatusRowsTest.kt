package com.example

import com.example.dashboard.LeadStatusOption
import com.example.dashboard.decodeLeadStatuses
import com.example.dashboard.encodeLeadStatuses
import com.example.dashboard.leadStatusFromRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeadStatusRowsTest {
    @Test fun fullRow() {
        assertEquals(LeadStatusOption("Warm", 8, "Ongoing"), leadStatusFromRow(mapOf("name" to "Warm", "position" to 8, "type" to "Ongoing")))
    }

    @Test fun missingPositionGoesLast() {
        assertEquals(99, leadStatusFromRow(mapOf("name" to "X"))?.position)
    }

    @Test fun blankNameIsDropped() {
        assertNull(leadStatusFromRow(mapOf("name" to "  ", "position" to 1)))
        assertNull(leadStatusFromRow(mapOf("position" to 1)))
    }

    @Test fun positionMayArriveAsDoubleOrString() {
        assertEquals(3, leadStatusFromRow(mapOf("name" to "A", "position" to 3.0))?.position)
        assertEquals(4, leadStatusFromRow(mapOf("name" to "A", "position" to "4"))?.position)
    }

    @Test fun cacheRoundTrips() {
        val list = listOf(LeadStatusOption("Maybe - ICP Less Indent", 2, "Open"), LeadStatusOption("Warm", 8, "Ongoing"))
        assertEquals(list, decodeLeadStatuses(encodeLeadStatuses(list)))
    }

    @Test fun damagedCacheGivesNothingInsteadOfCrashing() {
        assertEquals(emptyList<LeadStatusOption>(), decodeLeadStatuses("garbage"))
        assertEquals(emptyList<LeadStatusOption>(), decodeLeadStatuses(null))
    }
}
