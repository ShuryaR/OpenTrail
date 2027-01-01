package com.example.dashboard

import com.example.data.remote.str
import com.example.data.remote.integer

/** Everything the dashboard is computed from. Held in memory; never stored. */
data class DashboardData(
    val calls: List<DashCall>,
    val leads: List<DashRecord>,
    val deals: List<DashRecord>,
    val loadedAtMs: Long,
    /** True when some rows could not be read (a page failed or the row cap was hit), so totals may be low. */
    val partial: Boolean = false
)

/** A loaded dashboard and whose it is: another user signing in on this phone must not see it. */
data class LastDashboard(val user: String, val isManager: Boolean, val data: DashboardData)

/**
 * When the call happened: the `start_time` the app writes from the phone's clock, not `creation`,
 * which is when the row was uploaded (a call made offline on Sunday night syncs on Monday).
 */
fun callTimeText(row: Map<String, Any?>): String = row.str("start_time").ifBlank { row.str("creation") }

/**
 * A CRM Call Log row as a [DashCall], or null when it has neither a name nor an id. Outgoing calls
 * belong to the `caller`, incoming ones to the `receiver`, and either falls back to the row's owner.
 * The call's `note` is a link to a CRM note; the wrap-up writes the outcome as that note's title, so
 * [noteTitles] (note name to title) supplies the outcome.
 */
fun dashCallFromRow(row: Map<String, Any?>, timestampMs: Long, noteTitles: Map<String, String> = emptyMap()): DashCall? {
    val id = row.str("id").ifBlank { row.str("name") }
    if (id.isBlank()) return null
    val incoming = row.str("type").equals("Incoming", ignoreCase = true)
    val agent = (if (incoming) row.str("receiver") else row.str("caller"))
        .ifBlank { row.str("owner") }
    val status = row.str("status")
    return DashCall(
        id = id,
        agent = agent,
        timestampMs = timestampMs,
        outgoing = !incoming,
        missed = incoming && status.equals("No Answer", ignoreCase = true),
        durationSeconds = row.integer("duration"),
        status = status,
        outcome = outcomeOf(noteTitles[row.str("note")], null),
        contactKey = contactKeyOf(if (incoming) row.str("from") else row.str("to"), row.str("reference_docname"))
    )
}

/** A lead or deal row as a [DashRecord] owned by [ownerField], falling back to the row's owner. */
fun dashRecordFromRow(row: Map<String, Any?>, ownerField: String, createdMs: Long): DashRecord =
    DashRecord(
        agent = row.str(ownerField).ifBlank { row.str("owner") },
        createdMs = createdMs,
        source = row.str("source"),
        status = row.str("status")
    )

/** Role names from a Frappe User document's `roles` child table (rows like `{"role": "Sales User"}`). */
fun rolesFromUserDoc(doc: Map<String, Any?>): List<String> =
    (doc["roles"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.get("role") as? String }

/** Managers are users with the Sales Manager or System Manager role. */
fun isManagerRole(roles: List<String>): Boolean =
    roles.any { it.equals("Sales Manager", ignoreCase = true) || it.equals("System Manager", ignoreCase = true) }
