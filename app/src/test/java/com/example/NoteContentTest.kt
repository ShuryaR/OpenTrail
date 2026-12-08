package com.example

import com.example.callercard.parseNoteContent
import com.example.dashboard.Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteContentTest {
    @Test fun titleGivesOutcomeAndPrefixIsRemoved() {
        val n = parseNoteContent("Interested", "[Interested] wants demo")
        assertEquals(Outcome.INTERESTED, n.outcome); assertEquals("wants demo", n.text)
    }
    @Test fun htmlIsStripped() = assertEquals("Call back Friday", parseNoteContent("Updates", "<p>Call <b>back</b>&nbsp;Friday</p>").text)
    @Test fun entitiesDecoded() = assertEquals("A & B < C > D", parseNoteContent(null, "A &amp; B &lt; C &gt; D").text)
    @Test fun noTitleUsesPrefix() {
        val n = parseNoteContent(null, "[Not Interested] too costly")
        assertEquals(Outcome.NOT_INTERESTED, n.outcome); assertEquals("too costly", n.text)
    }
    @Test fun unknownTitleIsNone() {
        val n = parseNoteContent("Updates", "hi")
        assertEquals(Outcome.NONE, n.outcome); assertEquals("hi", n.text)
    }
    @Test fun blankInputs() {
        val n = parseNoteContent(null, null)
        assertEquals(Outcome.NONE, n.outcome); assertEquals("", n.text)
    }
    @Test fun whitespaceCollapsed() = assertEquals("a b c", parseNoteContent(null, "<div>a</div>\n<div>  b   c </div>").text)
}
