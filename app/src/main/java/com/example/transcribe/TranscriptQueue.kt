package com.example.transcribe

import com.example.data.local.CallLogEntity
import com.example.data.local.MIN_CONVERSATION_SECONDS
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The CRM record a transcript belongs to. */
data class CrmRecordRef(val doctype: String, val docname: String)

/** Calls waiting to be transcribed, and transcripts waiting to be sent to the CRM. */
class TranscriptQueue(
    private val dao: CallTranscriptDao,
    private val audioDir: File,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val postLock = Mutex()

    val all: Flow<List<CallTranscriptEntity>> = dao.observeAll()

    suspend fun hasWaiting(): Boolean = dao.nextWaiting() != null

    /** Keeps a copy of the recording for transcribing. False when there is no conversation to transcribe. */
    suspend fun add(call: CallLogEntity): Boolean {
        val recording = call.localAudioPath?.let(::File)?.takeIf { it.length() > 0L } ?: return false
        if (call.durationSeconds < MIN_CONVERSATION_SECONDS) return false
        audioDir.mkdirs()
        val copy = recording.copyTo(File(audioDir, "call_${call.id}.${recording.extension}"), overwrite = true)
        dao.insert(
            CallTranscriptEntity(
                callLogId = call.id,
                phoneNumber = call.phoneNumber,
                direction = call.direction,
                durationSeconds = call.durationSeconds,
                callTimestampMs = call.timestampMs,
                referenceDoctype = call.referenceDoctype,
                referenceDocname = call.referenceDocname,
                audioPath = copy.absolutePath
            )
        )
        return true
    }

    /**
     * Runs [transcribe] on every waiting recording. Each try is counted before it starts, so a recording that
     * crashes the app or the model is given up on instead of crashing it for ever.
     */
    suspend fun transcribeWaiting(
        transcribe: suspend (File, CallTranscriptEntity, TranscriptProgress, suspend (TranscriptProgress) -> Unit) -> List<TranscriptLine>
    ) {
        while (true) {
            val job = dao.nextWaiting() ?: return
            val recording = job.audioPath?.let(::File)
            if (recording == null || !recording.exists()) {
                dao.markFailed(job.callLogId, "The recording is missing")
                continue
            }
            if (job.attempts >= MAX_ATTEMPTS) {
                giveUp(job, job.error ?: "Transcription stopped $MAX_ATTEMPTS times")
                continue
            }
            dao.addAttempt(job.callLogId)
            try {
                val done = transcribe(recording, job, job.progress()) {
                    dao.saveProgress(job.callLogId, it.resumeAtSeconds, it.speaker, encodeLines(it.lines))
                }
                // Nobody spoke: there is nothing worth a note.
                if (done.isEmpty()) dao.delete(job.callLogId) else dao.markReady(job.callLogId, encodeLines(done))
                recording.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dao.setError(job.callLogId, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /**
     * Sends finished transcripts. [recordFor] finds where a transcript goes, or null while that is not in the CRM yet;
     * [post] creates the note and returns an error text, or null when it worked. Its last argument is true when
     * an earlier try may have reached the CRM without the phone hearing back. False if anything must be retried.
     */
    suspend fun postReady(
        recordFor: suspend (CallTranscriptEntity) -> CrmRecordRef?,
        post: suspend (CrmRecordRef, TranscriptNote, mayExist: Boolean) -> String?
    ): Boolean = postLock.withLock {
        deleteExpired()
        var allSent = true
        for (transcript in dao.ready()) {
            if (!textFitsCall(transcript)) {
                remove(transcript)
                continue
            }
            val record = recordFor(transcript) ?: continue
            dao.addAttempt(transcript.callLogId)
            val error = post(record, transcriptNote(transcript), transcript.attempts > 0)
            if (error == null) {
                dao.delete(transcript.callLogId)
            } else {
                dao.setError(transcript.callLogId, error)
                allSent = false
            }
        }
        allSent
    }

    /** Up to 1.3.0 a recording could hold an hour of something else. Nobody says that many words in a short call. */
    private fun textFitsCall(transcript: CallTranscriptEntity): Boolean {
        val words = decodeLines(transcript.lines).sumOf { it.text.split(' ').size }
        return words <= 60 + transcript.durationSeconds * 6
    }

    /** Forgets everything not yet sent. */
    suspend fun clear() = dao.all().forEach { remove(it) }

    /** A conversation whose call never reached the CRM must not stay on the phone for ever. */
    private suspend fun deleteExpired() {
        val oldest = now() - TimeUnit.DAYS.toMillis(KEEP_DAYS)
        dao.all().filter { it.callTimestampMs < oldest }.forEach { remove(it) }
    }

    private suspend fun giveUp(job: CallTranscriptEntity, error: String) {
        dao.markFailed(job.callLogId, error)
        job.audioPath?.let { File(it).delete() }
    }

    private suspend fun remove(transcript: CallTranscriptEntity) {
        dao.delete(transcript.callLogId)
        transcript.audioPath?.let { File(it).delete() }
    }

    private fun CallTranscriptEntity.progress() = TranscriptProgress(resumeAtSeconds, speaker, decodeLines(lines))

    companion object {
        const val MAX_ATTEMPTS = 3
        const val KEEP_DAYS = 30L
    }
}
