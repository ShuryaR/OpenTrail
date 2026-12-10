package com.example.queue

import com.example.data.local.CallLogEntity
import com.example.data.local.LeadEntity
import com.example.data.local.TaskEntity
import java.text.SimpleDateFormat
import java.util.Locale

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

/** Last 10 digits of a number, or "" when there are fewer (so a short or blank number never matches anything). */
fun phoneKey(raw: String?): String {
    val digits = raw.orEmpty().filter { it.isDigit() }
    return if (digits.length >= 10) digits.takeLast(10) else ""
}

private fun parseMs(text: String): Long? = runCatching {
    SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { isLenient = false }.parse(text.trim().take(19))?.time
}.getOrNull()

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
        val key = phoneKey(l.mobileNo.ifBlank { l.phone })
        val byPhone = if (key.isNotEmpty()) lastOutgoingByPhone[key] else null
        return listOfNotNull(byLead, byPhone).maxOrNull()
    }
    val taskLeads = dueCallTasks.filter { it.referenceDoctype.contains("Lead", ignoreCase = true) }.map { it.referenceDocname }.toSet()

    val newUncalled = mutableListOf<Pair<Long, QueueItem>>()
    val followUps = mutableListOf<QueueItem>()
    val hot = mutableListOf<QueueItem>()
    val seen = HashSet<String>()
    for (l in leads) {
        val phone = l.mobileNo.ifBlank { l.phone }
        if (phoneKey(phone).isEmpty() || l.status.equals("Disqualified", ignoreCase = true)) continue
        val last = lastCall(l)
        val item = { reason: QueueReason -> QueueItem(l.name, l.leadName.ifBlank { l.name }, phone, l.status, reason) }
        val modified = parseMs(l.modified)
        when {
            l.status.equals("New", ignoreCase = true) && last == null && modified != null && nowMs - modified >= TWO_HOURS_MS ->
                newUncalled += modified to item(QueueReason.NEW_UNCALLED)
            l.name in taskLeads -> followUps += item(QueueReason.FOLLOW_UP_DUE)
            (l.status.equals("Warm", ignoreCase = true) || l.status.equals("Qualified", ignoreCase = true)) &&
                (last == null || nowMs - last >= WEEK_MS) -> hot += item(QueueReason.HOT_QUIET)
        }
    }
    return (newUncalled.sortedBy { it.first }.map { it.second } + followUps + hot)
        .filter { seen.add(it.leadName) }
        .take(limit)
}
