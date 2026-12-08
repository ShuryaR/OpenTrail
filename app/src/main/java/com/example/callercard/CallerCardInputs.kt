package com.example.callercard

import com.example.dashboard.outcomeOf
import com.example.data.local.CallLogDao
import com.example.data.local.ContactDao
import com.example.data.local.DealDao
import com.example.data.local.LeadDao
import com.example.data.local.TaskDao
import com.example.util.PhoneNormalizer

/**
 * Everything the incoming-call card needs for [rawPhone], from the local cache only (so it works
 * offline and shows instantly). A deal wins over a lead, and a lead over a contact. Never throws:
 * a blank or unmatched number gives `known = false`.
 */
suspend fun assembleCallerCardInput(
    rawPhone: String?,
    leadDao: LeadDao,
    dealDao: DealDao,
    contactDao: ContactDao,
    callLogDao: CallLogDao,
    taskDao: TaskDao
): CallerCardInput {
    val phone = rawPhone.orEmpty().trim()
    val normalized = PhoneNormalizer.normalize(phone)
    if (normalized.isBlank()) return CallerCardInput(phone = phone, known = false)

    val deal = dealDao.findByNormalizedPhone(normalized)
    val lead = if (deal == null) leadDao.findByNormalizedPhone(normalized) else null
    val contact = if (deal == null && lead == null) contactDao.findByNormalizedPhone(normalized) else null

    val base = when {
        deal != null -> CallerCardInput(
            phone = phone, known = true,
            displayName = deal.contactName.ifBlank { deal.dealTitle }, company = deal.organization,
            kind = "Deal", status = deal.dealStage.ifBlank { deal.status },
            dealValue = deal.dealValue, currency = deal.currency, lastNote = deal.lastNote,
            docType = "CRM Deal", docName = deal.name
        )
        lead != null -> CallerCardInput(
            phone = phone, known = true, displayName = lead.leadName, company = lead.organization,
            kind = "Lead", status = lead.status, lastNote = lead.lastNote, docType = "CRM Lead", docName = lead.name
        )
        contact != null -> CallerCardInput(
            phone = phone, known = true, displayName = contact.fullName, company = contact.companyName,
            kind = "Contact", docType = "Contact", docName = contact.name
        )
        else -> return CallerCardInput(phone = phone, known = false)
    }

    val last = callLogDao.latestForPhone(normalized)
    val task = taskDao.nextOpenForRecord(base.docType, base.docName)
    return base.copy(
        lastCall = last?.let { CardLastCall(it.timestampMs, it.durationSeconds, outcomeOf(it.disposition, it.note)) },
        lastNote = last?.note?.trim().orEmpty().ifBlank { base.lastNote },
        nextTask = task?.let { CardTask(it.title, it.dueDate) }
    )
}
