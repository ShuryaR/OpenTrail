package com.example.callercard

import com.example.dashboard.Outcome
import com.example.dashboard.outcomeOf

/** [label] is the wrap-up label exactly as written (e.g. "Warm"); "" when there is none. */
data class ParsedNote(val outcome: Outcome, val text: String, val label: String = "")

private val TAG = Regex("<[^>]*>")
private val SPACES = Regex("\\s+")
private val PREFIX = Regex("^\\[[^\\]]+]\\s*")

/**
 * A CRM note as the call screen uses it. The wrap-up writes the outcome as the note's title and
 * `[Outcome] text` as its content; notes written in the CRM web UI hold HTML. Returns the outcome
 * (from the title, else the content prefix) and the content as plain text without that prefix.
 */
fun parseNoteContent(title: String?, contentHtml: String?): ParsedNote {
    val plain = (contentHtml ?: "")
        .replace(TAG, " ")
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace(SPACES, " ")
        .trim()
    val outcome = outcomeOf(title, plain)
    val label = com.example.dashboard.outcomeLabelOf(title, plain)
    val text = if (outcome != Outcome.NONE) plain.replaceFirst(PREFIX, "") else plain
    return ParsedNote(outcome, text.trim(), label)
}
