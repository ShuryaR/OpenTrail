package com.example

import com.example.dashboard.DashCall
import com.example.dashboard.DashRecord
import com.example.dashboard.MillisRange
import com.example.dashboard.Outcome
import com.example.dashboard.PeriodWindows
import com.example.dashboard.aggregate
import com.example.dashboard.changeLabel
import com.example.dashboard.talkHours
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardAggregatorTest {
    private val windows = PeriodWindows(current = MillisRange(1000, 2000), previous = MillisRange(0, 1000))
    private var n = 0
    private fun call(
        agent: String = "a@x.com", at: Long = 1500, outgoing: Boolean = true, missed: Boolean = false,
        seconds: Int = 30, status: String = "Completed", outcome: Outcome = Outcome.NONE, id: String = "c${n++}"
    ) = DashCall(id, agent, at, outgoing, missed, seconds, status, outcome)

    private fun agg(calls: List<DashCall>, leads: List<DashRecord> = emptyList(), deals: List<DashRecord> = emptyList()) =
        aggregate(calls, leads, deals, windows)

    @Test fun countsMadePickedNotAnswered() {
        val s = agg(listOf(call(), call(seconds = 0, status = "No Answer"), call(status = "Busy", seconds = 0))).single().current
        assertEquals(3, s.callsMade); assertEquals(1, s.pickedUp); assertEquals(2, s.notAnswered)
    }

    @Test fun missedIncomingNotCountedAsMade() {
        val s = agg(listOf(call(outgoing = false, missed = true, seconds = 0, status = "No Answer"))).single().current
        assertEquals(0, s.callsMade); assertEquals(0, s.conversations)
    }

    @Test fun conversationRuleMatchesIsConversation() {
        val s = agg(listOf(
            call(seconds = 9), call(seconds = 9, outcome = Outcome.CONNECTED), call(seconds = 10)
        )).single().current
        assertEquals(2, s.conversations)
    }

    @Test fun talkSecondsSumAndHours() {
        val s = agg(listOf(call(seconds = 1800), call(seconds = 1800))).single().current
        assertEquals(3600L, s.talkSeconds); assertEquals(1.0, s.talkHours(), 0.0001)
    }

    @Test fun outcomesCountedWithNoneBucket() {
        val s = agg(listOf(call(outcome = Outcome.INTERESTED), call(outcome = Outcome.INTERESTED), call())).single().current
        assertEquals(2, s.outcomes[Outcome.INTERESTED]); assertEquals(1, s.outcomes[Outcome.NONE])
    }

    @Test fun windowBoundaries() {
        val s = agg(listOf(call(at = 1000), call(at = 2000), call(at = 999), call(at = 0))).single()
        assertEquals(1, s.current.callsMade)   // 1000 in, 2000 out
        assertEquals(2, s.previous.callsMade)  // 999 and 0 in
    }

    @Test fun duplicateIdsCountedOnce() {
        val s = agg(listOf(call(id = "same"), call(id = "same"))).single().current
        assertEquals(1, s.callsMade)
    }

    @Test fun blankAgentIsGroupedNotDropped() {
        val r = agg(listOf(call(agent = ""), call(agent = "a@x.com")))
        assertEquals(setOf("", "a@x.com"), r.map { it.agent }.toSet())
    }

    @Test fun leadsAndDealsPerAgent() {
        val r = agg(emptyList(),
            leads = listOf(DashRecord("a@x.com", 1500), DashRecord("a@x.com", 1600), DashRecord("a@x.com", 500)),
            deals = listOf(DashRecord("b@x.com", 1500))).associateBy { it.agent }
        assertEquals(2, r.getValue("a@x.com").current.leads); assertEquals(1, r.getValue("a@x.com").previous.leads)
        assertEquals(1, r.getValue("b@x.com").current.deals)
    }

    @Test fun changeLabelHandlesZeroPrevious() {
        assertEquals("new", changeLabel(5, 0)); assertEquals("0", changeLabel(0, 0))
        assertEquals("+3", changeLabel(5, 2)); assertEquals("-2", changeLabel(2, 4)); assertEquals("0", changeLabel(4, 4))
    }

    @Test fun sortedByConversationsDescThenName() {
        val r = agg(listOf(call(agent = "b@x.com"), call(agent = "a@x.com"), call(agent = "c@x.com"), call(agent = "c@x.com")))
        assertEquals(listOf("c@x.com", "a@x.com", "b@x.com"), r.map { it.agent })
        assertTrue(r.first().current.conversations >= r.last().current.conversations)
    }
}
