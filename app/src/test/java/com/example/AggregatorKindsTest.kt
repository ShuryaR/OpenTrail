package com.example

import com.example.dashboard.DashCall
import com.example.dashboard.MillisRange
import com.example.dashboard.Outcome
import com.example.dashboard.PeriodWindows
import com.example.dashboard.aggregate
import com.example.dashboard.dashCallFromRow
import org.junit.Assert.assertEquals
import org.junit.Test

class AggregatorKindsTest {
    private fun call(id: String, ts: Long, key: String, agent: String = "a@x.in", outgoing: Boolean = true) = DashCall(
        id = id, agent = agent, timestampMs = ts, outgoing = outgoing, missed = false,
        durationSeconds = 30, status = "Completed", outcome = Outcome.NONE, contactKey = key
    )

    private val windows = PeriodWindows(current = MillisRange(4_000, 10_000), previous = MillisRange(0, 4_000))

    @Test fun callsMadeAreSplitIntoNewAndFollowUps() {
        val stats = aggregate(
            listOf(call("1", 1_000, "X"), call("2", 5_000, "X"), call("3", 6_000, "Y")),
            emptyList(), emptyList(), windows
        ).single()
        assertEquals(1, stats.current.followUps); assertEquals(1, stats.current.newCalls)
        assertEquals(1, stats.previous.newCalls); assertEquals(0, stats.previous.followUps)
    }

    @Test fun anotherAgentsEarlierCallDoesNotMakeThisAgentsCallAFollowUp() {
        val stats = aggregate(
            listOf(call("1", 1_000, "X", agent = "b@x.in"), call("2", 5_000, "X", agent = "a@x.in")),
            emptyList(), emptyList(), windows
        ).first { it.agent == "a@x.in" }
        assertEquals(1, stats.current.newCalls); assertEquals(0, stats.current.followUps)
    }

    @Test fun incomingCallsAreNotInTheSplitButStillCountAsEarlierHistory() {
        val stats = aggregate(
            listOf(call("1", 1_000, "X", outgoing = false), call("2", 5_000, "X")),
            emptyList(), emptyList(), windows
        ).single()
        assertEquals(1, stats.current.followUps); assertEquals(0, stats.current.newCalls)
    }

    @Test fun theContactComesFromTheNumberDialledOrTheLinkedRecord() {
        val out = dashCallFromRow(mapOf("id" to "1", "type" to "Outgoing", "to" to "+91 98765 43210", "from" to "+91 99999 00000", "caller" to "a@x.in"), 1L)
        assertEquals("9876543210", out?.contactKey)
        val inc = dashCallFromRow(mapOf("id" to "2", "type" to "Incoming", "to" to "+91 99999 00000", "from" to "98765 43210", "receiver" to "a@x.in"), 1L)
        assertEquals("9876543210", inc?.contactKey)
        val linked = dashCallFromRow(mapOf("id" to "3", "type" to "Outgoing", "reference_docname" to "CRM-LEAD-5", "caller" to "a@x.in"), 1L)
        assertEquals("CRM-LEAD-5", linked?.contactKey)
    }
}
