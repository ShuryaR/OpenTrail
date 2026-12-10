package com.example.dashboard

/** Leads created in a window under one [key] (a source or an agent), and how many of them are now Qualified. */
data class ConvRow(val key: String, val leads: Int, val qualified: Int)

fun ratePercent(row: ConvRow): Int = if (row.leads <= 0) 0 else row.qualified * 100 / row.leads

private fun group(leads: List<DashRecord>, range: MillisRange, keyOf: (DashRecord) -> String): List<ConvRow> =
    leads.filter { range.contains(it.createdMs) }
        .groupBy(keyOf)
        .map { (key, rows) -> ConvRow(key, rows.size, rows.count { it.status.trim().equals("Qualified", ignoreCase = true) }) }
        .sortedWith(compareByDescending<ConvRow> { it.leads }.thenBy { it.key })

/** Leads created in [range], by lead source; a blank source is "(none)". */
fun conversionBySource(leads: List<DashRecord>, range: MillisRange): List<ConvRow> =
    group(leads, range) { it.source.trim().ifBlank { "(none)" } }

/** Leads created in [range], by owner; a blank owner is "(unassigned)". */
fun conversionByAgent(leads: List<DashRecord>, range: MillisRange): List<ConvRow> =
    group(leads, range) { it.agent.trim().ifBlank { "(unassigned)" } }
