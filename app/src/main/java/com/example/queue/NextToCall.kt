package com.example.queue

import com.example.data.local.CallLogEntity
import com.example.data.local.LeadEntity
import com.example.data.local.TaskEntity

enum class QueueReason { NEW_UNCALLED, FOLLOW_UP_DUE, HOT_QUIET }

data class QueueItem(
    val leadName: String,
    val displayName: String,
    val phone: String,
    val status: String,
    val reason: QueueReason
)

private const val TWO_HOURS_MS = 2L * 3600_000
private const val WEEK_MS = 7L * 24 * 3600_000
private const val NEW_WINDOW_MS = 14L * 24 * 3600_000

/** Last 10 digits of a number, or "" when there are fewer (so a short or blank number never matches anything). */
fun phoneKey(raw: String?): String {
    val digits = raw.orEmpty().filter { it.isDigit() }
    return if (digits.length >= 10) digits.takeLast(10) else ""
}

private fun parseMs(text: String): Long? = parseCrmTime(text)

/** The lead's usable number: mobile, else phone, whichever has at least ten digits. */
private fun usablePhone(l: LeadEntity): String = listOf(l.mobileNo, l.phone).firstOrNull { phoneKey(it).isNotEmpty() }.orEmpty()

/**
 * Who to ring next, best first: new leads nobody has called yet (older than two hours, oldest first), then leads with
 * a call task due, then Warm/Qualified leads with no outgoing call for a week. A lead appears once, under its first
 * reason. Leads without a usable number, and Disqualified ones, are left out. A call belongs to a lead by its link, or
 * else by the last ten digits of the number.
 */
fun nextToCall(
    leads: List<LeadEntity>,
    calls: List<CallLogEntity>,
    dueCallTasks: List<TaskEntity>,
    nowMs: Long,
    limit: Int = 5
): List<QueueItem> {
    val lastOutgoingByLead = HashMap<String, Long>()
    val lastOutgoingByPhone = HashMap<String, Long>()
    for (c in calls) {
        if (!c.direction.equals("OUTGOING", ignoreCase = true)) continue
        c.referenceDocname?.takeIf { it.isNotBlank() }?.let { lastOutgoingByLead.merge(it, c.timestampMs, ::maxOf) }
        for (k in listOf(phoneKey(c.phoneNumber), phoneKey(c.normalizedPhone))) {
            if (k.isNotEmpty()) lastOutgoingByPhone.merge(k, c.timestampMs, ::maxOf)
        }
    }
    fun lastCall(l: LeadEntity): Long? {
        val byLead = lastOutgoingByLead[l.name]
        val key = phoneKey(usablePhone(l))
        val byPhone = if (key.isNotEmpty()) lastOutgoingByPhone[key] else null
        return listOfNotNull(byLead, byPhone).maxOrNull()
    }
    val taskLeads = dueCallTasks.filter { it.referenceDoctype.contains("Lead", ignoreCase = true) }.map { it.referenceDocname }.toSet()

    val newUncalled = mutableListOf<Pair<Long, QueueItem>>()
    val followUps = mutableListOf<QueueItem>()
    val hot = mutableListOf<QueueItem>()
    val seen = HashSet<String>()
    for (l in leads) {
        val phone = usablePhone(l)
        if (phoneKey(phone).isEmpty() || l.status.equals("Disqualified", ignoreCase = true)) continue
        val last = lastCall(l)
        val item = { reason: QueueReason -> QueueItem(l.name, l.leadName.ifBlank { l.name }, phone, l.status, reason) }
        val modified = parseMs(l.modified)
        when {
            l.status.equals("New", ignoreCase = true) && last == null && modified != null &&
                nowMs - modified in TWO_HOURS_MS..NEW_WINDOW_MS ->
                newUncalled += modified to item(QueueReason.NEW_UNCALLED)
            l.name in taskLeads -> followUps += item(QueueReason.FOLLOW_UP_DUE)
            (l.status.equals("Warm", ignoreCase = true) || l.status.equals("Qualified", ignoreCase = true)) &&
                (last == null || nowMs - last >= WEEK_MS) -> hot += item(QueueReason.HOT_QUIET)
        }
    }
    val news = newUncalled.sortedBy { it.first }.map { it.second }
    val ordered = news + followUps + hot
    // Every reason that has someone keeps at least one slot, so a long run of new leads cannot push the rest out.
    val guaranteed = listOfNotNull(news.firstOrNull(), followUps.firstOrNull(), hot.firstOrNull())
    val picked = (guaranteed + ordered).distinctBy { it.leadName }.take(limit).toSet()
    val seenPhones = HashSet<String>()
    return ordered.filter { it in picked }.filter { seen.add(it.leadName) && seenPhones.add(phoneKey(it.phone)) }
}
