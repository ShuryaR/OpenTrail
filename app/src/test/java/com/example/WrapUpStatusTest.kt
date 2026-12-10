package com.example

import com.example.dashboard.BUILT_IN_LEAD_STATUSES
import com.example.dashboard.wrapUpStatusChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WrapUpStatusTest {
    private val options = BUILT_IN_LEAD_STATUSES

    @Test fun connectedOnANewLeadMovesIt() =
        assertEquals("Connected", wrapUpStatusChange("Connected", true, "New", true, options))

    @Test fun noLeadMeansNoChange() = assertNull(wrapUpStatusChange("Connected", false, null, true, options))

    @Test fun sameStatusMeansNoChange() = assertNull(wrapUpStatusChange("Warm", true, "Warm", true, options))

    @Test fun sameStatusIgnoresCase() = assertNull(wrapUpStatusChange("warm", true, "Warm", true, options))

    @Test fun switchOffMeansNoChange() = assertNull(wrapUpStatusChange("Connected", true, "New", false, options))

    @Test fun nothingSelectedMeansNoChange() = assertNull(wrapUpStatusChange(null, true, "New", true, options))

    @Test fun anOldLabelThatIsNotACrmStatusIsNeverSent() {
        assertNull(wrapUpStatusChange("Busy", true, "New", true, options))
        assertNull(wrapUpStatusChange("Junk", true, "New", true, options))
    }

    @Test fun newIsNeverSentBack() = assertNull(wrapUpStatusChange("New", true, "Connected", true, options))

    @Test fun aStatusAddedInTheCrmIsAccepted() {
        val more = options + com.example.dashboard.LeadStatusOption("Meeting Booked", 4, "Ongoing")
        assertEquals("Meeting Booked", wrapUpStatusChange("Meeting Booked", true, "Connected", true, more))
    }
}
