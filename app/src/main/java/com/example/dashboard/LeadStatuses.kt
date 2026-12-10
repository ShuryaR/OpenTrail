package com.example.dashboard

/** One row of the CRM's `CRM Lead Status` list. */
data class LeadStatusOption(val name: String, val position: Int, val type: String)

/** The statuses the CRM had on 2026-12-10; used until the real list has been fetched. */
val BUILT_IN_LEAD_STATUSES: List<LeadStatusOption> = listOf(
    LeadStatusOption("New", 1, "Open"),
    LeadStatusOption("Attempting Contact", 2, "Open"),
    LeadStatusOption("Maybe - ICP Less Indent", 2, "Open"),
    LeadStatusOption("Connected", 3, "Ongoing"),
    LeadStatusOption("Nurture", 4, "On Hold"),
    LeadStatusOption("Qualified", 5, "Won"),
    LeadStatusOption("Disqualified", 6, "Lost"),
    LeadStatusOption("Not Connected", 7, "Open"),
    LeadStatusOption("Warm", 8, "Ongoing")
)

/** The wrap-up chips: every status in the CRM's own order, except "New" (a call never leaves a lead as new). */
fun callStatusOptions(all: List<LeadStatusOption>): List<LeadStatusOption> =
    all.filterNot { it.name.trim().equals("New", ignoreCase = true) }
        .sortedWith(compareBy({ it.position }, { it.name }))

private val STATUS_OUTCOMES: Map<String, Outcome> = mapOf(
    "connected" to Outcome.CONNECTED,
    "warm" to Outcome.INTERESTED,
    "qualified" to Outcome.INTERESTED,
    "nurture" to Outcome.CALLBACK_LATER,
    "attempting contact" to Outcome.BUSY,
    "not connected" to Outcome.BUSY,
    "disqualified" to Outcome.NOT_INTERESTED,
    "maybe - icp less indent" to Outcome.NOT_INTERESTED
)

/** The dashboard group a CRM lead status belongs to; "New", blanks and statuses it does not know are [Outcome.NONE]. */
fun outcomeForStatus(name: String?): Outcome = STATUS_OUTCOMES[name?.trim()?.lowercase().orEmpty()] ?: Outcome.NONE

/** A `CRM Lead Status` row as an option; null without a name. A missing position sorts last. */
fun leadStatusFromRow(row: Map<String, Any?>): LeadStatusOption? {
    val name = (row["name"] as? String)?.trim().orEmpty()
    if (name.isEmpty()) return null
    val position = when (val p = row["position"]) {
        is Number -> p.toInt()
        is String -> p.trim().toDoubleOrNull()?.toInt()
        else -> null
    } ?: 99
    return LeadStatusOption(name, position, (row["type"] as? String).orEmpty())
}

/** One status per line as `name<TAB>position<TAB>type`, for the small on-phone copy of the CRM's list. */
fun encodeLeadStatuses(list: List<LeadStatusOption>): String =
    list.joinToString("\n") { "${it.name}\t${it.position}\t${it.type}" }

/** Reads [encodeLeadStatuses]; damaged lines are skipped, so a bad copy gives an empty list, never a crash. */
fun decodeLeadStatuses(text: String?): List<LeadStatusOption> =
    text.orEmpty().lines().mapNotNull { line ->
        val parts = line.split('\t')
        val position = parts.getOrNull(1)?.toIntOrNull()
        if (parts.size >= 3 && parts[0].isNotBlank() && position != null) LeadStatusOption(parts[0], position, parts[2]) else null
    }

/**
 * The lead status a wrap-up should send, or null for no change: nothing chosen, no lead, the switch is off, the
 * choice is not one of the CRM's statuses (an old label), it is "New", or the lead already has it.
 */
fun wrapUpStatusChange(
    selected: String?,
    hasLead: Boolean,
    currentStatus: String?,
    apply: Boolean,
    options: List<LeadStatusOption>
): String? {
    if (!apply || !hasLead) return null
    val choice = options.firstOrNull { it.name.equals(selected?.trim(), ignoreCase = true) }?.name ?: return null
    if (choice.equals("New", ignoreCase = true)) return null
    return choice.takeUnless { it.equals(currentStatus?.trim(), ignoreCase = true) }
}
