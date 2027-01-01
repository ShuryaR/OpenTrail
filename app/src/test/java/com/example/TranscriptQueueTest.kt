package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.CallLogEntity
import com.example.transcribe.CrmRecordRef
import com.example.transcribe.TranscriptDatabase
import com.example.transcribe.TranscriptLine
import com.example.transcribe.TranscriptNote
import com.example.transcribe.TranscriptProgress
import com.example.transcribe.TranscriptQueue
import com.example.transcribe.TranscriptStatus
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TranscriptQueueTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val audioDir = File(context.filesDir, "transcribe-test")
    private var nowMs = 1_000_000_000_000L
    private lateinit var db: TranscriptDatabase
    private lateinit var queue: TranscriptQueue
    private val dao get() = db.transcriptDao()
    private val words = listOf(TranscriptLine(0, 0, "vanakkam"))

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, TranscriptDatabase::class.java).allowMainThreadQueries().build()
        queue = TranscriptQueue(dao, audioDir) { nowMs }
    }
    @After fun tearDown() { db.close(); audioDir.deleteRecursively() }

    private fun call(id: Long = 1, seconds: Int = 60): CallLogEntity {
        val recording = File(context.cacheDir, "rec$id.m4a").apply { writeText("audio") }
        return CallLogEntity(
            id = id, phoneNumber = "+917904183832", normalizedPhone = "7904183832", direction = "OUTGOING",
            durationSeconds = seconds, timestampMs = nowMs, localAudioPath = recording.path
        )
    }
    private val lead: suspend (Any) -> CrmRecordRef? = { CrmRecordRef("CRM Lead", "L1") }

    @Test fun theUploadDeletingItsRecordingDoesNotStopTranscribing() = runBlocking<Unit> {
        val call = call()
        assertTrue(queue.add(call))
        File(call.localAudioPath!!).delete()
        var heard = ""
        queue.transcribeWaiting { file, _, _, _ -> heard = file.readText(); words }
        assertEquals("audio", heard)
        assertEquals(TranscriptStatus.READY.name, dao.all().single().status)
        assertEquals(0, audioDir.listFiles()!!.size)
    }

    @Test fun shortOrUnrecordedCallsAreSkipped() = runBlocking<Unit> {
        assertFalse(queue.add(call(seconds = 4)))
        assertFalse(queue.add(call().copy(localAudioPath = null)))
        assertFalse(queue.hasWaiting())
    }

    @Test fun silentCallLeavesNothingBehind() = runBlocking<Unit> {
        queue.add(call())
        queue.transcribeWaiting { _, _, _, _ -> emptyList() }
        assertTrue(dao.all().isEmpty())
    }

    @Test fun aBadRecordingIsGivenUpOnAndTheNextOneStillRuns() = runBlocking<Unit> {
        queue.add(call(1)); queue.add(call(2).copy(timestampMs = nowMs + 1))
        var tries = 0
        queue.transcribeWaiting { file, _, _, _ -> if (file.name.startsWith("call_1")) { tries++; error("damaged") } else words }
        assertEquals(TranscriptQueue.MAX_ATTEMPTS, tries)
        assertEquals(listOf("FAILED", "READY"), dao.all().sortedBy { it.callLogId }.map { it.status })
        assertEquals("damaged", dao.all().first { it.callLogId == 1L }.error)
        assertEquals(0, audioDir.listFiles()!!.size)
    }

    @Test fun stoppedWorkKeepsItsPlace() = runBlocking<Unit> {
        queue.add(call())
        runCatching {
            queue.transcribeWaiting { _, _, _, save -> save(TranscriptProgress(42f, 1, words)); throw CancellationException("stopped") }
        }
        var from = TranscriptProgress()
        queue.transcribeWaiting { _, _, start, _ -> from = start; words }
        assertEquals(TranscriptProgress(42f, 1, words), from)
    }

    private suspend fun addReady() { queue.add(call()); queue.transcribeWaiting { _, _, _, _ -> words } }

    @Test fun anHourOfWordsIsNotPostedOnAShortCall() = runBlocking<Unit> {
        queue.add(call(seconds = 11))
        queue.transcribeWaiting { _, _, _, _ -> listOf(TranscriptLine(0, 0, "word ".repeat(2_000).trim())) }
        assertTrue(queue.postReady(lead) { _, _, _ -> error("must not be sent") })
        assertTrue(dao.all().isEmpty())
    }

    @Test fun sentTranscriptIsForgotten() = runBlocking<Unit> {
        addReady()
        val sent = mutableListOf<TranscriptNote>()
        assertTrue(queue.postReady(lead) { _, note, mayExist -> assertFalse(mayExist); sent += note; null })
        assertTrue(sent.single().contentHtml.contains("vanakkam"))
        assertTrue(dao.all().isEmpty())
    }

    @Test fun transcriptWaitsForALeadWithoutBeingAnError() = runBlocking<Unit> {
        addReady()
        assertTrue(queue.postReady({ null }) { _, _, _ -> error("must not post") })
        assertEquals(1, dao.ready().size)
    }

    @Test fun retryAfterAnErrorChecksForAnEarlierCopy() = runBlocking<Unit> {
        addReady()
        assertFalse(queue.postReady(lead) { _, _, _ -> "timeout" })
        assertEquals("timeout", dao.ready().single().error)
        assertTrue(queue.postReady(lead) { _, _, mayExist -> assertTrue(mayExist); null })
    }

    @Test fun unclaimedTranscriptsAreDeletedAfter30Days() = runBlocking<Unit> {
        addReady(); queue.add(call(2))
        nowMs += 31L * 24 * 60 * 60 * 1000
        queue.postReady({ null }) { _, _, _ -> null }
        assertTrue(dao.all().isEmpty())
        assertEquals(0, audioDir.listFiles()!!.size)
    }

    @Test fun turningItOffForgetsEverything() = runBlocking<Unit> {
        addReady(); queue.add(call(2))
        queue.clear()
        assertTrue(dao.all().isEmpty())
        assertEquals(0, audioDir.listFiles()!!.size)
    }
}
