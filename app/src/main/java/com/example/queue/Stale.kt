package com.example.queue

import com.example.data.local.LeadEntity
import java.text.SimpleDateFormat
import java.util.Locale

const val STALE_DAYS = 30

/** The Leads-tab chip that shows only stale leads. */
const val STALE_FILTER = "Stale 30d"
private const val DAY_MS = 24L * 3600_000
private const val CLOCK_TRUST_DAYS = 60

private fun modifiedMs(lead: LeadEntity): Long? = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { isLenient = false }.parse(lead.modified.trim().take(19))?.time
}.getOrNull()

/** Open lead (not Disqualified/Qualified) whose last change is at least [days] days before [nowMs]. Unreadable or future dates are not stale. */
fun isStaleLead(lead: LeadEntity, nowMs: Long, days: Int = STALE_DAYS): Boolean {
    if (lead.status.equals("Disqualified", true) || lead.status.equals("Qualified", true)) return false
    val modified = modifiedMs(lead) ?: return false
    return modified <= nowMs && nowMs - modified >= days * DAY_MS
}

/**
 * The stale leads. If the newest change anywhere is more than 60 days behind [nowMs] the phone's clock (or the data)
 * cannot be trusted and nothing is flagged, rather than flagging every lead.
 */
fun staleLeads(leads: List<LeadEntity>, nowMs: Long, days: Int = STALE_DAYS): List<LeadEntity> {
    val newest = leads.mapNotNull(::modifiedMs).maxOrNull() ?: return emptyList()
    if (nowMs - newest > CLOCK_TRUST_DAYS * DAY_MS) return emptyList()
    return leads.filter { isStaleLead(it, nowMs, days) }
}
