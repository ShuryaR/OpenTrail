package com.example

import com.example.callercard.parseNoteContent
import com.example.dashboard.Outcome
import com.example.data.repository.CrmRepository
import com.example.transcribe.CallTranscriptEntity
import com.example.transcribe.CrmRecordRef
import com.example.transcribe.TranscriptLine
import com.example.transcribe.TranscriptionStatus
import com.example.transcribe.countFromAnswer
import com.example.transcribe.decodeLines
import com.example.transcribe.encodeLines
import com.example.transcribe.noteAsText
import com.example.transcribe.transcriptNote
import com.example.ui.components.transcriptionSummary
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscriptNoteTest {
    private val lines = listOf(TranscriptLine(0, 0, "Price <5 & ok?"), TranscriptLine(72, 1, "[Junk] seri sir"))
    private val transcript = CallTranscriptEntity(
        callLogId = 7, phoneNumber = "+917904183832", direction = "OUTGOING", durationSeconds = 141,
        callTimestampMs = 1_765_976_640_000L, lines = encodeLines(lines)
    )

    @Test fun linesSurviveStorage() = assertEquals(lines, decodeLines(encodeLines(lines)))

    @Test fun damagedLinesAreSkipped() =
        assertEquals(listOf(TranscriptLine(3, 1, "ok")), decodeLines("rubbish\n3\t1\tok\nx\ty\tz\n"))

    @Test fun noteNamesTheCallAndWarnsAboutErrors() {
        val note = transcriptNote(transcript, TimeZone.getTimeZone("Asia/Kolkata"))
        assertEquals("Call transcript, 17 Dec 2025, 6:34 PM", note.title)
        assertTrue(note.contentHtml.contains("may contain errors"))
        assertTrue(note.contentHtml.contains("Outgoing call, 02:21"))
        assertTrue(note.contentHtml.contains("<p><strong>Speaker A</strong> (00:00): Price &lt;5 &amp; ok?</p>"))
    }

    @Test fun timesCountFromTheAnswerNotFromDialling() {
        val rang = listOf(TranscriptLine(2, 0, "ringtone"), TranscriptLine(24, 0, "hello"), TranscriptLine(40, 1, "sollu"))
        assertEquals(listOf(0, 0, 16), countFromAnswer(rang, audioSeconds = 52f, talkSeconds = 28).map { it.startSeconds })
        // The phone's own recorder starts at the answer, and can end a moment early.
        assertEquals(rang, countFromAnswer(rang, audioSeconds = 59.5f, talkSeconds = 60))
    }

    @Test fun aTimeSharedByLinesIsShownOnce() {
        val same = listOf(TranscriptLine(5, 0, "hello"), TranscriptLine(5, 1, "sollu"))
        val html = transcriptNote(transcript.copy(lines = encodeLines(same))).contentHtml
        assertTrue(html.endsWith("<p><strong>Speaker A</strong> (00:05): hello</p><p><strong>Speaker B</strong>: sollu</p>"))
    }

    @Test fun transcriptIsNeverReadAsACallOutcome() {
        val note = transcriptNote(transcript)
        assertEquals(Outcome.NONE, parseNoteContent(note.title, note.contentHtml).outcome)
    }

    @Test fun htmlNotesReadAsTextInTheApp() {
        val text = noteAsText(transcriptNote(transcript).contentHtml)
        assertTrue(text.contains("Speaker A (00:00): Price <5 & ok?\nSpeaker B (01:12): [Junk] seri sir"))
        assertEquals("plain, 3 < 5 & up", noteAsText("plain, 3 < 5 & up"))
    }

    @Test fun duplicateCheckEscapesQuotes() = assertEquals(
        "[[\"reference_doctype\",\"=\",\"CRM Lead\"],[\"reference_docname\",\"=\",\"L\\\"1\"],[\"title\",\"=\",\"T\"]]",
        CrmRepository.noteFilters(CrmRecordRef("CRM Lead", "L\"1"), "T")
    )

    @Test fun summarySaysWhatIsLeft() {
        assertTrue(transcriptionSummary(TranscriptionStatus()).isEmpty())
        assertEquals("1 call waiting to be transcribed.", transcriptionSummary(TranscriptionStatus(waiting = 1)).single())
    }
}
