package com.example.queue

import com.example.data.local.LeadEntity
import java.text.SimpleDateFormat
import java.util.Locale

const val STALE_DAYS = 30

/** The Leads-tab chip that shows only stale leads. */
const val STALE_FILTER = "Stale 30d"
private const val DAY_MS = 24L * 3600_000

private val CRM_TIME = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { isLenient = false }
}

/** A CRM `yyyy-MM-dd HH:mm:ss` time (fractions ignored) in the phone's zone, or null. One formatter per thread. */
fun parseCrmTime(text: String): Long? = runCatching { CRM_TIME.get()!!.parse(text.trim().take(19))?.time }.getOrNull()

private fun modifiedMs(lead: LeadEntity): Long? = parseCrmTime(lead.modified)

/** Open lead (not Disqualified/Qualified) whose last change is at least [days] days before [nowMs]. Unreadable or future dates are not stale. */
fun isStaleLead(lead: LeadEntity, nowMs: Long, days: Int = STALE_DAYS): Boolean {
    if (lead.status.equals("Disqualified", true) || lead.status.equals("Qualified", true)) return false
    return isStaleAt(modifiedMs(lead) ?: return false, nowMs, days)
}

private fun isStaleAt(modified: Long, nowMs: Long, days: Int) = modified <= nowMs && nowMs - modified >= days * DAY_MS

/**
 * The stale leads. If the newest change anywhere is more than [days] days behind [nowMs] the phone's clock (or the data)
 * cannot be trusted and nothing is flagged, rather than flagging every lead.
 */
fun staleLeads(leads: List<LeadEntity>, nowMs: Long, days: Int = STALE_DAYS): List<LeadEntity> {
    val times = leads.map { it to modifiedMs(it) }                       // each date parsed once
    val newest = times.mapNotNull { it.second }.maxOrNull() ?: return emptyList()
    if (nowMs - newest > days * DAY_MS) return emptyList()               // trust window = stale window
    return times.filter { (lead, ms) ->
        ms != null && !lead.status.equals("Disqualified", true) && !lead.status.equals("Qualified", true) && isStaleAt(ms, nowMs, days)
    }.map { it.first }
}
