package com.example.dashboard

/** A call reduced to what telling "new" from "follow-up" needs. */
data class KindedCall(val id: String, val timestampMs: Long, val contactKey: String)

data class CallKindCounts(val newCalls: Int = 0, val followUps: Int = 0)

/**
 * Who a call was with: the last 10 digits of the number (so "+91 98765 43210" and "09876543210" match), else the
 * lead or deal it is linked to, else "" (unknown, always counted as new).
 */
fun contactKeyOf(phone: String?, reference: String?): String {
    val digits = phone.orEmpty().filter { it.isDigit() }
    if (digits.length >= 10) return digits.takeLast(10)
    return reference.orEmpty().trim()
}

/**
 * Splits [counted] into first calls and follow-ups. A call is a follow-up when [history] holds an earlier call with
 * the same contact; it is new otherwise. [counted] is normally a subset of [history], and only sees as far back as
 * [history] reaches.
 */
fun classifyCalls(history: List<KindedCall>, counted: List<KindedCall>): CallKindCounts {
    val firstByContact = HashMap<String, KindedCall>()
    for (call in history.distinctBy { it.id }) {
        if (call.contactKey.isBlank()) continue
        val seen = firstByContact[call.contactKey]
        if (seen == null || isEarlier(call, seen)) firstByContact[call.contactKey] = call
    }
    var newCalls = 0
    var followUps = 0
    for (call in counted.distinctBy { it.id }) {
        val first = firstByContact[call.contactKey]
        if (call.contactKey.isNotBlank() && first != null && first.id != call.id && isEarlier(first, call)) followUps++ else newCalls++
    }
    return CallKindCounts(newCalls, followUps)
}

private fun isEarlier(a: KindedCall, b: KindedCall): Boolean =
    a.timestampMs < b.timestampMs || (a.timestampMs == b.timestampMs && a.id < b.id)
