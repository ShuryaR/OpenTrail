package com.example.dashboard

/** What a call came to, as recorded in the wrap-up. [NONE] means nothing usable was recorded. */
enum class Outcome(val label: String) {
    CONNECTED("Connected"),
    INTERESTED("Interested"),
    CALLBACK_LATER("Callback Later"),
    BUSY("Busy"),
    NOT_INTERESTED("Not Interested"),
    JUNK("Junk"),
    NONE("No outcome logged");

    companion object {
        /** An outcome label the app writes, or a CRM lead status name (which the wrap-up now writes instead). */
        fun fromLabel(text: String?): Outcome? =
            entries.firstOrNull { it != NONE && it.label.equals(text?.trim(), ignoreCase = true) }
                ?: outcomeForStatus(text).takeIf { it != NONE }
    }
}

/**
 * The outcome of a call: the [disposition] field when it names one, otherwise the `[Label]` the
 * wrap-up writes at the start of the call's [note] (the CRM call log has no disposition field).
 */
fun outcomeOf(disposition: String?, note: String?): Outcome {
    Outcome.fromLabel(disposition)?.let { return it }
    val text = note?.trimStart().orEmpty()
    if (!text.startsWith("[")) return Outcome.NONE
    val end = text.indexOf(']')
    if (end < 0) return Outcome.NONE
    return Outcome.fromLabel(text.substring(1, end)) ?: Outcome.NONE
}
