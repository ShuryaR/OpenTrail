package com.example.dashboard

import java.util.TimeZone

/** The numbers shown for one period: the signed-in agent's own stats and everyone's, best first. */
data class DashboardView(
    val me: AgentStats,
    val team: List<AgentStats>,
    /** Leads created in the period by source and by owner, with how many are Qualified now (shown to managers only). */
    val bySource: List<ConvRow> = emptyList(),
    val byAgent: List<ConvRow> = emptyList()
)

/** Recomputes the view from loaded [data] for [period]. An agent with no activity gets zeros, not null. */
fun buildDashboardView(
    data: DashboardData,
    period: DashboardPeriod,
    me: String,
    nowMs: Long,
    zone: TimeZone = TimeZone.getDefault()
): DashboardView {
    val windows = periodWindows(period, nowMs, zone)
    val team = aggregate(data.calls, data.leads, data.deals, windows)
    val mine = team.firstOrNull { it.agent == me } ?: AgentStats(me, PeriodStats(), PeriodStats())
    return DashboardView(mine, team, conversionBySource(data.leads, windows.current), conversionByAgent(data.leads, windows.current))
}
