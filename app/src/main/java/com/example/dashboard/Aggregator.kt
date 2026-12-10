package com.example.dashboard

import com.example.data.local.MIN_CONVERSATION_SECONDS

/** One CRM call, already attributed to an agent. [agent] is a Frappe user id, "" when unknown. */
data class DashCall(
    val id: String,
    val agent: String,
    val timestampMs: Long,
    val outgoing: Boolean,
    val missed: Boolean,
    val durationSeconds: Int,
    val status: String,
    val outcome: Outcome,
    /** Who the call was with, from [contactKeyOf]; "" when unknown. */
    val contactKey: String = ""
)

/** A lead or deal created at [createdMs] and owned by [agent]. */
data class DashRecord(val agent: String, val createdMs: Long, val source: String = "", val status: String = "")

data class PeriodStats(
    val callsMade: Int = 0,
    val pickedUp: Int = 0,
    val notAnswered: Int = 0,
    val conversations: Int = 0,
    val talkSeconds: Long = 0,
    val outcomes: Map<Outcome, Int> = emptyMap(),
    val leads: Int = 0,
    val deals: Int = 0,
    /** Outgoing calls to a contact never called before, and to one called before. */
    val newCalls: Int = 0,
    val followUps: Int = 0
)

fun PeriodStats.talkHours(): Double = talkSeconds / 3600.0

data class AgentStats(val agent: String, val current: PeriodStats, val previous: PeriodStats)

private val NOT_PICKED_UP = setOf("no answer", "busy")

private fun statsFor(calls: List<DashCall>, leads: Int, deals: Int, kinds: CallKindCounts): PeriodStats {
    val made = calls.filter { it.outgoing }
    val picked = made.count { it.durationSeconds > 0 && it.status.lowercase() !in NOT_PICKED_UP }
    return PeriodStats(
        callsMade = made.size,
        pickedUp = picked,
        notAnswered = made.size - picked,
        conversations = calls.count {
            !it.missed && (it.durationSeconds >= MIN_CONVERSATION_SECONDS || it.outcome == Outcome.CONNECTED)
        },
        talkSeconds = calls.sumOf { it.durationSeconds.toLong() },
        outcomes = calls.groupingBy { it.outcome }.eachCount(),
        leads = leads,
        deals = deals,
        newCalls = kinds.newCalls,
        followUps = kinds.followUps
    )
}

/**
 * Per-agent numbers for the current window and the comparison window. Calls are de-duplicated by id
 * first. Agents with no activity in either window are still listed if they appear in any input.
 */
fun aggregate(
    calls: List<DashCall>,
    leads: List<DashRecord>,
    deals: List<DashRecord>,
    windows: PeriodWindows
): List<AgentStats> {
    val uniqueCalls = calls.distinctBy { it.id }
    val agents = (uniqueCalls.map { it.agent } + leads.map { it.agent } + deals.map { it.agent }).toSet()
    return agents.map { agent ->
        // New vs follow-up looks only at this agent's own calls, so the own and team views agree.
        val agentCalls = uniqueCalls.filter { it.agent == agent }
        val history = agentCalls.map { KindedCall(it.id, it.timestampMs, it.contactKey) }
        fun stats(range: MillisRange): PeriodStats {
            val inRange = agentCalls.filter { range.contains(it.timestampMs) }
            return statsFor(
                calls = inRange,
                leads = leads.count { it.agent == agent && range.contains(it.createdMs) },
                deals = deals.count { it.agent == agent && range.contains(it.createdMs) },
                kinds = classifyCalls(history, inRange.filter { it.outgoing }.map { KindedCall(it.id, it.timestampMs, it.contactKey) })
            )
        }
        AgentStats(agent, stats(windows.current), stats(windows.previous))
    }.sortedWith(compareByDescending<AgentStats> { it.current.conversations }.thenBy { it.agent })
}

/** "+3", "-2", "0", or "new" when there was nothing before. */
fun changeLabel(current: Int, previous: Int): String = when {
    previous == 0 && current > 0 -> "new"
    current > previous -> "+${current - previous}"
    current < previous -> "-${previous - current}"
    else -> "0"
}
