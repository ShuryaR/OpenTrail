package com.example

import com.example.dashboard.BUILT_IN_LEAD_STATUSES
import com.example.dashboard.LeadStatusOption
import com.example.dashboard.Outcome
import com.example.dashboard.callStatusOptions
import com.example.dashboard.outcomeForStatus
import com.example.dashboard.outcomeOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LeadStatusesTest {
    @Test fun builtInListMatchesTheCrm() {
        assertEquals(
            listOf("New", "Attempting Contact", "Maybe - ICP Less Indent", "Connected", "Nurture", "Qualified", "Disqualified", "Not Connected", "Warm").sorted(),
            BUILT_IN_LEAD_STATUSES.map { it.name }.sorted()
        )
    }

    @Test fun callOptionsDropNewAndFollowTheCrmOrder() {
        val names = callStatusOptions(BUILT_IN_LEAD_STATUSES).map { it.name }
        assertFalse("New" in names)
        assertEquals(listOf("Attempting Contact", "Maybe - ICP Less Indent", "Connected", "Nurture", "Qualified", "Disqualified", "Not Connected", "Warm"), names)
    }

    @Test fun aStatusAddedInTheCrmAppearsInPositionOrder() {
        val all = BUILT_IN_LEAD_STATUSES + LeadStatusOption("Meeting Booked", 4, "Ongoing")
        val options = callStatusOptions(all)
        assertEquals(true, options.any { it.name == "Meeting Booked" })
        assertEquals(options.map { it.position }.sorted(), options.map { it.position })
    }

    @Test fun everyStatusMapsToADashboardGroup() {
        assertEquals(Outcome.CONNECTED, outcomeForStatus("Connected"))
        assertEquals(Outcome.INTERESTED, outcomeForStatus("Warm"))
        assertEquals(Outcome.INTERESTED, outcomeForStatus("Qualified"))
        assertEquals(Outcome.CALLBACK_LATER, outcomeForStatus("Nurture"))
        assertEquals(Outcome.BUSY, outcomeForStatus("Attempting Contact"))
        assertEquals(Outcome.BUSY, outcomeForStatus("Not Connected"))
        assertEquals(Outcome.NOT_INTERESTED, outcomeForStatus("Disqualified"))
        assertEquals(Outcome.NOT_INTERESTED, outcomeForStatus("Maybe - ICP Less Indent"))
    }

    @Test fun newUnknownAndBlankMapToNone() {
        assertEquals(Outcome.NONE, outcomeForStatus("New"))
        assertEquals(Outcome.NONE, outcomeForStatus("Some Future Status"))
        assertEquals(Outcome.NONE, outcomeForStatus(null))
        assertEquals(Outcome.NONE, outcomeForStatus("  "))
    }

    @Test fun mappingIgnoresCase() = assertEquals(Outcome.INTERESTED, outcomeForStatus("  warm "))

    @Test fun noteTitledWithACrmStatusCounts() {
        assertEquals(Outcome.INTERESTED, outcomeOf(null, "[Warm] asked for demo"))
        assertEquals(Outcome.BUSY, outcomeOf("Not Connected", null))
    }

    @Test fun oldLabelsStillWork() {
        assertEquals(Outcome.JUNK, outcomeOf(null, "[Junk] wrong number"))
        assertEquals(Outcome.CALLBACK_LATER, outcomeOf("Callback Later", null))
        assertEquals(Outcome.INTERESTED, outcomeOf(null, "[Interested] x"))
    }
}
