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

private fun progressRank(type: String): Int = when (type.trim().lowercase()) {
    "open" -> 0
    "ongoing", "on hold" -> 1
    "won", "lost" -> 2
    else -> 0
}

/**
 * Whether the wrap-up should tick "update lead status" by default: only for a move forward. A lead that is already
 * Won or Lost is never moved by default, and a no-answer call never pulls a good lead backwards. The agent can
 * still tick it by hand.
 */
fun statusPreTicked(current: String?, next: String, options: List<LeadStatusOption>): Boolean {
    val cur = options.firstOrNull { it.name.equals(current?.trim(), ignoreCase = true) } ?: return true
    val nxt = options.firstOrNull { it.name.equals(next.trim(), ignoreCase = true) } ?: return false
    if (cur.name.equals("New", ignoreCase = true)) return true
    val curRank = progressRank(cur.type)
    if (curRank >= 2) return false
    val nextRank = progressRank(nxt.type)
    return nextRank > curRank || (nextRank == curRank && nxt.position > cur.position)
}

/** The wrap-up chips: the CRM statuses, plus an old or unknown disposition already on the call so it stays visible and clearable. */
fun wrapUpChips(options: List<LeadStatusOption>, selected: String?): List<String> {
    val names = callStatusOptions(options).map { it.name }
    val extra = selected?.trim().orEmpty()
    return if (extra.isNotEmpty() && names.none { it.equals(extra, ignoreCase = true) }) names + extra else names
}

/** Lead statuses that could not be sent (no signal), as `lead<TAB>status` lines, to be sent on the next sync. */
fun encodePendingStatuses(map: Map<String, String>): String = map.entries.joinToString("\n") { "${it.key}\t${it.value}" }

fun decodePendingStatuses(text: String?): Map<String, String> =
    text.orEmpty().lines().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) parts[0] to parts[1] else null
    }.toMap()

/** The CRM's deal stages on 2026-12-11 (`CRM Deal Status`); used until the real list has been fetched. */
val BUILT_IN_DEAL_STAGES: List<LeadStatusOption> = listOf(
    LeadStatusOption("Meeting to Book", 1, "Open"),
    LeadStatusOption("Discovery Done", 2, "Open"),
    LeadStatusOption("Demo / Process Audit", 3, "Ongoing"),
    LeadStatusOption("Proposal Sent", 4, "Ongoing"),
    LeadStatusOption("Negotiation", 5, "Ongoing"),
    LeadStatusOption("Ready to Close", 6, "Ongoing"),
    LeadStatusOption("Won", 7, "Won"),
    LeadStatusOption("Stalled", 8, "On Hold"),
    LeadStatusOption("Lost", 9, "Lost")
)

/** The stage to send for a deal-linked call, with the same guarantees as [wrapUpStatusChange]: a canonical CRM stage name, only when it differs. */
fun dealStageChange(selected: String?, hasDeal: Boolean, currentStatus: String?, apply: Boolean, options: List<LeadStatusOption>): String? =
    wrapUpStatusChange(selected, hasDeal, currentStatus, apply, options)

/** Key under which a deal's unsent stage is kept in the pending list, so it never collides with a lead of the same name. */
fun pendingKeyForDeal(docname: String): String = "deal:$docname"

/** A queued status is dropped only when the CRM answered with a validation error; a 5xx, an expired session or rate limit keeps it. */
fun dropPendingOn(httpCode: Int): Boolean = httpCode in setOf(400, 409, 417, 422)

/** The pending list after a flush: what was sent or refused is removed, entries saved meanwhile are kept, the rest stays waiting. */
fun settlePending(current: Map<String, String>, resolved: Set<String>, stillWaiting: Map<String, String>): Map<String, String> =
    current.filterKeys { it !in resolved } + stillWaiting
