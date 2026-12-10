package com.example

import com.example.data.local.LeadEntity
import com.example.queue.isStaleLead
import com.example.queue.staleLeads
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StaleTest {
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val now = fmt.parse("2026-12-10 12:00:00")!!.time
    private fun lead(name: String, status: String, modified: String) = LeadEntity(
        name = name, leadName = name, organization = "", status = status, email = "", phone = "", mobileNo = "9876543210",
        normalizedPhone = "", source = "", lastNote = "", modified = modified
    )

    @Test fun anOpenLeadUntouchedForThirtyDaysIsStale() {
        assertTrue(isStaleLead(lead("a", "Connected", "2026-11-09 11:00:00"), now))
        assertFalse(isStaleLead(lead("a", "Connected", "2026-11-11 11:00:00"), now))
    }

    @Test fun finishedLeadsAreNeverStale() {
        assertFalse(isStaleLead(lead("a", "Disqualified", "2026-01-01 00:00:00"), now))
        assertFalse(isStaleLead(lead("a", "Qualified", "2026-01-01 00:00:00"), now))
    }

    @Test fun anUnreadableOrFutureDateIsNotStale() {
        assertFalse(isStaleLead(lead("a", "New", "garbage"), now))
        assertFalse(isStaleLead(lead("a", "New", ""), now))
        assertFalse(isStaleLead(lead("a", "New", "2027-06-01 00:00:00"), now))
    }

    @Test fun aClockYearsOffDoesNotMakeEverythingStale() {
        // Phone clock set far in the future: nothing newer than the newest lead may be judged against it blindly.
        val farFuture = fmt.parse("2031-01-01 00:00:00")!!.time
        val leads = listOf(lead("a", "New", "2026-12-09 00:00:00"), lead("b", "New", "2026-12-01 00:00:00"))
        assertEquals(0, staleLeads(leads, farFuture).size)
    }

    @Test fun staleLeadsListsOnlyTheStaleOnes() {
        val leads = listOf(lead("old", "Warm", "2026-10-01 00:00:00"), lead("fresh", "Warm", "2026-12-09 00:00:00"), lead("done", "Disqualified", "2026-01-01 00:00:00"))
        assertEquals(listOf("old"), staleLeads(leads, now).map { it.name })
    }

    @Test fun aClockFortyDaysFastIsNotTrusted() {
        val fast = now + 40L * 24 * 3600_000
        val leads = listOf(lead("a", "New", "2026-12-09 00:00:00"), lead("b", "Warm", "2026-11-01 00:00:00"))
        assertEquals(0, staleLeads(leads, fast).size)
    }
}
