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
 * The recognised label a call was wrapped up with, exactly as written (an app label or a CRM lead status name), from
 * the [disposition] field or else the `[Label]` prefix of the [note]; "" when there is none.
 */
fun outcomeLabelOf(disposition: String?, note: String?): String {
    if (Outcome.fromLabel(disposition) != null) return disposition.orEmpty().trim()
    val text = note?.trimStart().orEmpty()
    if (!text.startsWith("[")) return ""
    val end = text.indexOf(']')
    if (end < 0) return ""
    val label = text.substring(1, end).trim()
    return if (Outcome.fromLabel(label) != null) label else ""
}

/**
 * The outcome of a call: the [disposition] field when it names one, otherwise the `[Label]` the
 * wrap-up writes at the start of the call's [note] (the CRM call log has no disposition field).
 */
fun outcomeOf(disposition: String?, note: String?): Outcome =
    Outcome.fromLabel(outcomeLabelOf(disposition, note)) ?: Outcome.NONE
