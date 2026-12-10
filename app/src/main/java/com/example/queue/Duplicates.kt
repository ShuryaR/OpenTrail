package com.example.queue

import com.example.data.local.LeadEntity

/** Leads that already hold [phone] (compared by last ten digits, mobile or phone field), open ones first. */
fun duplicateLeads(phone: String, leads: List<LeadEntity>): List<LeadEntity> {
    val key = phoneKey(phone)
    if (key.isEmpty()) return emptyList()
    return leads.filter { phoneKey(it.mobileNo) == key || phoneKey(it.phone) == key }
        .sortedBy { it.status.equals("Disqualified", ignoreCase = true) }
}

/** The lead a call may be linked to without asking: the first open match; a Disqualified lead is never picked for the agent. */
fun linkableDuplicate(phone: String, leads: List<LeadEntity>): LeadEntity? =
    duplicateLeads(phone, leads).firstOrNull { !it.status.equals("Disqualified", ignoreCase = true) }
