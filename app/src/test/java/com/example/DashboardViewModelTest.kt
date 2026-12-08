package com.example

import com.example.dashboard.DashCall
import com.example.dashboard.DashRecord
import com.example.dashboard.DashboardData
import com.example.dashboard.DashboardPeriod
import com.example.dashboard.Outcome
import com.example.dashboard.buildDashboardView
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class DashboardViewModelTest {
    private val tz = TimeZone.getTimeZone("Asia/Kolkata")
    private val now = 1_800_000_000_000L // fixed instant
    private fun call(agent: String, id: String, at: Long = now - 60_000) =
        DashCall(id, agent, at, true, false, 30, "Completed", Outcome.NONE)

    private fun data(vararg calls: DashCall) = DashboardData(calls.toList(), emptyList<DashRecord>(), emptyList(), now)

    @Test fun meIsTheMatchingAgent() {
        val v = buildDashboardView(data(call("a@x.com", "1"), call("b@x.com", "2"), call("b@x.com", "3")), DashboardPeriod.MONTH, "b@x.com", now, tz)
        assertEquals("b@x.com", v.me.agent); assertEquals(2, v.me.current.callsMade)
    }

    @Test fun meIsZeroWhenAgentHasNoActivity() {
        val v = buildDashboardView(data(call("a@x.com", "1")), DashboardPeriod.MONTH, "nobody@x.com", now, tz)
        assertEquals("nobody@x.com", v.me.agent); assertEquals(0, v.me.current.callsMade); assertEquals(0, v.me.previous.callsMade)
    }

    @Test fun teamSortedByConversations() {
        val v = buildDashboardView(data(call("a@x.com", "1"), call("b@x.com", "2"), call("b@x.com", "3")), DashboardPeriod.MONTH, "a@x.com", now, tz)
        assertEquals(listOf("b@x.com", "a@x.com"), v.team.map { it.agent })
    }
}
