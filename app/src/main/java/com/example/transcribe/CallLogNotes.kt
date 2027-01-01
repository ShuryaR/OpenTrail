package com.example.transcribe

import com.example.data.remote.FrappeApiService
import com.example.data.remote.str
import retrofit2.Response

/** The name a call gets in the CRM, chosen by the phone so a retry cannot log it twice. */
fun crmCallId(callLogId: Long, timestampMs: Long) = "onebook-$callLogId-$timestampMs"

/**
 * Puts a transcript on the call itself, for numbers that are only a contact, or not in the CRM at all. A CRM call
 * has room for one note, so when the rep already wrote one the transcript goes below it.
 */
class CallLogNotes(private val service: suspend () -> FrappeApiService) {

    /** Null while the call itself has not reached the CRM; the transcript then waits for it. */
    suspend fun recordFor(transcript: CallTranscriptEntity): CrmRecordRef? {
        val id = crmCallId(transcript.callLogId, transcript.callTimestampMs)
        // Anything but "not there" is left for post() to meet and report.
        val code = runCatching { service().getResource(DOCTYPE, id).code() }.getOrNull()
        return if (code == 404) null else CrmRecordRef(DOCTYPE, id)
    }

    /** Null when the note is in the CRM, otherwise what went wrong. Safe to repeat. */
    suspend fun post(call: CrmRecordRef, note: TranscriptNote): String? {
        val api = service()
        val current = api.getResource(DOCTYPE, call.docname)
        if (!current.isSuccessful) return problem(current)
        val noteName = current.body()?.data?.str("note").orEmpty()
        return if (noteName.isBlank()) createAndLink(api, call, note) else addBelow(api, noteName, note)
    }

    private suspend fun createAndLink(api: FrappeApiService, call: CrmRecordRef, note: TranscriptNote): String? {
        val name = existingNote(api, call, note) ?: run {
            val created = api.createResource(
                NOTE_DOCTYPE,
                mapOf(
                    "title" to note.title, "content" to note.contentHtml,
                    "reference_doctype" to DOCTYPE, "reference_docname" to call.docname
                )
            )
            if (!created.isSuccessful) return problem(created)
            created.body()?.data?.str("name").orEmpty()
        }
        val linked = api.updateResource(DOCTYPE, call.docname, mapOf("note" to name))
        return if (linked.isSuccessful) null else problem(linked)
    }

    /** A note made by an earlier try that was cut off before the call pointed to it. */
    private suspend fun existingNote(api: FrappeApiService, call: CrmRecordRef, note: TranscriptNote): String? {
        val filters = "[[\"reference_doctype\",\"=\",\"$DOCTYPE\"]," +
            "[\"reference_docname\",\"=\",\"${call.docname}\"],[\"title\",\"=\",\"${note.title}\"]]"
        return api.listResources(NOTE_DOCTYPE, fields = "[\"name\"]", filters = filters)
            .body()?.data?.firstOrNull()?.str("name")?.ifBlank { null }
    }

    private suspend fun addBelow(api: FrappeApiService, noteName: String, note: TranscriptNote): String? {
        val current = api.getResource(NOTE_DOCTYPE, noteName)
        if (!current.isSuccessful) return problem(current)
        val doc = current.body()?.data
        val text = doc?.str("content").orEmpty()
        if (doc?.str("title") == note.title || note.title in text) return null
        val joined = "$text<p><strong>${note.title}</strong></p>${note.contentHtml}"
        val updated = api.updateResource(NOTE_DOCTYPE, noteName, mapOf("content" to joined))
        return if (updated.isSuccessful) null else problem(updated)
    }

    private fun problem(response: Response<*>) = "The CRM refused the transcript (HTTP ${response.code()})"

    companion object {
        const val DOCTYPE = "CRM Call Log"
        private const val NOTE_DOCTYPE = "FCRM Note"
    }
}
