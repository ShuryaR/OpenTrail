package com.example

import com.example.data.remote.FrappeApiService
import com.example.data.remote.FrappeDocEnvelope
import com.example.data.remote.FrappeListEnvelope
import com.example.transcribe.CallLogNotes
import com.example.transcribe.CallTranscriptEntity
import com.example.transcribe.CrmRecordRef
import com.example.transcribe.TranscriptNote
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class CallLogNotesTest {
    private val crm = FakeCrm()
    private val notes = CallLogNotes { crm }
    private val call = CrmRecordRef("CRM Call Log", "onebook-7-1000")
    private val note = TranscriptNote("Call transcript, 1 Jan 2027, 2:30 PM", "<p>vanakkam</p>")
    private val transcript = CallTranscriptEntity(
        callLogId = 7, phoneNumber = "1", direction = "OUTGOING", durationSeconds = 60, callTimestampMs = 1000
    )

    @Test fun waitsUntilTheCallIsInTheCrm() = runBlocking<Unit> {
        assertNull(notes.recordFor(transcript))
        crm.addCall()
        assertEquals(call, notes.recordFor(transcript))
    }

    @Test fun aCallWithoutANoteGetsOne() = runBlocking<Unit> {
        crm.addCall()
        assertNull(notes.post(call, note))
        assertEquals("N1", crm.docs[call.docname]!!["note"])
        assertEquals(note.contentHtml, crm.docs["N1"]!!["content"])
    }

    @Test fun theRepsOwnNoteIsKeptAndRepeatingAddsNothing() = runBlocking<Unit> {
        crm.addCall("note" to "REP")
        crm.docs["REP"] = mapOf("title" to "Connected", "content" to "<p>Wants a demo</p>")
        assertNull(notes.post(call, note))
        val once = crm.docs["REP"]!!["content"] as String
        assertTrue(once.startsWith("<p>Wants a demo</p>") && once.endsWith(note.contentHtml))
        assertNull(notes.post(call, note))
        assertEquals(once, crm.docs["REP"]!!["content"])
    }

    @Test fun aNoteCutOffBeforeLinkingIsNotMadeTwice() = runBlocking<Unit> {
        crm.addCall()
        crm.refuseUpdates = true
        assertNotNull(notes.post(call, note))
        crm.refuseUpdates = false
        assertNull(notes.post(call, note))
        assertEquals(1, crm.created)
        assertEquals("N1", crm.docs[call.docname]!!["note"])
    }

    /** Just enough of Frappe's document API. Any other request fails the test. */
    private class FakeCrm : FrappeApiService by unused() {
        val docs = mutableMapOf<String, Map<String, Any?>>()
        var created = 0
        var refuseUpdates = false

        fun addCall(vararg fields: Pair<String, Any?>) { docs["onebook-7-1000"] = mapOf("name" to "onebook-7-1000", *fields) }

        override suspend fun getResource(doctype: String, name: String) = docs[name]?.let { Response.success(FrappeDocEnvelope(it)) } ?: refused(404)

        override suspend fun createResource(doctype: String, payload: Map<String, Any?>): Response<FrappeDocEnvelope> {
            val name = "N${++created}"
            docs[name] = payload + ("name" to name)
            return Response.success(FrappeDocEnvelope(docs[name]!!))
        }

        override suspend fun updateResource(doctype: String, name: String, payload: Map<String, Any?>): Response<FrappeDocEnvelope> {
            if (refuseUpdates) return refused(500)
            docs[name] = docs[name]!! + payload
            return Response.success(FrappeDocEnvelope(docs[name]!!))
        }

        override suspend fun listResources(doctype: String, fields: String, limit: Int, start: Int, orderBy: String, filters: String?) =
            Response.success(FrappeListEnvelope(docs.values.filter { it["reference_docname"] == "onebook-7-1000" }))

        private fun <T> refused(code: Int): Response<T> = Response.error(code, ResponseBody.create(null, ""))
    }
}

private fun unused(): FrappeApiService = Proxy.newProxyInstance(
    FrappeApiService::class.java.classLoader, arrayOf(FrappeApiService::class.java)
) { _, method, _ -> error("unexpected ${method.name}") } as FrappeApiService
