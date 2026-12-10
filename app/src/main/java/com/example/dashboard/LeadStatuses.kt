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
