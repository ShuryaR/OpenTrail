package com.example.transcribe

import com.example.data.local.CallDirection
import com.example.util.PhoneNormalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The CRM note a transcript becomes. The content is HTML, which is what the CRM's note field holds. */
data class TranscriptNote(val title: String, val contentHtml: String)

private const val WARNING = "Auto transcript, may contain errors. Speakers A and B are told apart by voice, so labels can swap."

fun transcriptNote(transcript: CallTranscriptEntity, zone: TimeZone = TimeZone.getDefault()): TranscriptNote {
    val at = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US).apply { timeZone = zone }.format(Date(transcript.callTimestampMs))
    val direction = runCatching { CallDirection.valueOf(transcript.direction).label }.getOrDefault("Call")
    val body = decodeLines(transcript.lines).joinToString("") { line ->
        val name = if (line.speaker == 0) "A" else "B"
        "<p><strong>Speaker $name</strong> (${PhoneNormalizer.formatDuration(line.startSeconds)}): ${escapeHtml(line.text)}</p>"
    }
    return TranscriptNote(
        title = "Call transcript, $at",
        contentHtml = "<p><em>$WARNING</em></p>" +
            "<p>$direction call, ${PhoneNormalizer.formatDuration(transcript.durationSeconds)}</p>" + body
    )
}

/** Lines as stored on the phone: `start<TAB>speaker<TAB>text`, one per line. */
fun encodeLines(lines: List<TranscriptLine>): String =
    lines.joinToString("\n") { "${it.startSeconds}\t${it.speaker}\t${it.text.replace(Regex("[\\t\\n]"), " ")}" }

/** Reads [encodeLines]; damaged lines are skipped. */
fun decodeLines(stored: String): List<TranscriptLine> = stored.lines().mapNotNull { row ->
    val parts = row.split('\t', limit = 3)
    val start = parts[0].toIntOrNull()
    val speaker = parts.getOrNull(1)?.toIntOrNull()
    if (parts.size == 3 && start != null && speaker != null) TranscriptLine(start, speaker, parts[2]) else null
}

private val BLOCK_END = Regex("(?i)<br\\s*/?>|</(p|div|li|h[1-6])>")
private val TAG = Regex("</?[a-zA-Z][^>]*>")

/** A note's text for this app's screens: notes written on the web, and transcripts, are HTML. */
fun noteAsText(content: String): String {
    if (!TAG.containsMatchIn(content)) return content
    return content.replace(BLOCK_END, "\n").replace(TAG, "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        .replace(Regex("\n{3,}"), "\n\n").trim()
}

private fun escapeHtml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
