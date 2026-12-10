package com.example

import com.example.dashboard.ConvRow
import com.example.dashboard.DashRecord
import com.example.dashboard.MillisRange
import com.example.dashboard.conversionByAgent
import com.example.dashboard.conversionBySource
import com.example.dashboard.dashRecordFromRow
import com.example.dashboard.ratePercent
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversionTest {
    private val range = MillisRange(1_000, 5_000)
    private fun lead(agent: String, source: String, status: String, at: Long = 2_000) = DashRecord(agent, at, source, status)

    @Test fun groupsBySourceAndCountsQualified() {
        val leads = listOf(
            lead("a", "ABM", "Qualified"), lead("a", "ABM", "New"), lead("b", "ABM", "Warm"),
            lead("b", "Google Ads", "qualified")
        )
        assertEquals(listOf(ConvRow("ABM", 3, 1), ConvRow("Google Ads", 1, 1)), conversionBySource(leads, range))
    }

    @Test fun aBlankSourceIsShownAsNone_andLeadsOutsideTheWindowAreIgnored() {
        val leads = listOf(lead("a", "", "New"), lead("a", "  ", "Qualified"), lead("a", "ABM", "Qualified", at = 9_000))
        assertEquals(listOf(ConvRow("(none)", 2, 1)), conversionBySource(leads, range))
    }

    @Test fun biggestGroupFirstThenByName() {
        val leads = listOf(lead("a", "B", "New"), lead("a", "A", "New"), lead("a", "C", "New"), lead("a", "C", "New"))
        assertEquals(listOf("C", "A", "B"), conversionBySource(leads, range).map { it.key })
    }

    @Test fun groupsByAgentWithABlankOwnerShownAsUnassigned() {
        val leads = listOf(lead("a@x.in", "ABM", "Qualified"), lead("", "ABM", "New"))
        assertEquals(listOf(ConvRow("(unassigned)", 1, 0), ConvRow("a@x.in", 1, 1)), conversionByAgent(leads, range))
    }

    @Test fun theRateIsAWholePercentAndSafeForNoLeads() {
        assertEquals(33, ratePercent(ConvRow("x", 3, 1)))
        assertEquals(0, ratePercent(ConvRow("x", 0, 0)))
    }

    @Test fun emptyInputGivesEmptyOutput() {
        assertEquals(emptyList<ConvRow>(), conversionBySource(emptyList(), range))
    }

    @Test fun aLeadRowCarriesItsSourceAndStatus() {
        val r = dashRecordFromRow(mapOf("lead_owner" to "a@x.in", "source" to "ABM", "status" to "Warm"), "lead_owner", 7L)
        assertEquals(DashRecord("a@x.in", 7L, "ABM", "Warm"), r)
    }
}
