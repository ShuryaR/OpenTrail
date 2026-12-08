package com.example

import com.example.dashboard.Outcome
import com.example.dashboard.outcomeOf
import org.junit.Assert.assertEquals
import org.junit.Test

class OutcomeTest {
    @Test fun prefixInNoteIsRead() = assertEquals(Outcome.INTERESTED, outcomeOf(null, "[Interested] wants demo"))
    @Test fun dispositionFieldWinsOverNote() = assertEquals(Outcome.BUSY, outcomeOf("Busy", "[Connected] x"))
    @Test fun caseInsensitive() = assertEquals(Outcome.NOT_INTERESTED, outcomeOf(null, "[not interested] no"))
    @Test fun noPrefixIsNone() = assertEquals(Outcome.NONE, outcomeOf(null, "just a note"))
    @Test fun unclosedBracketIsNone() = assertEquals(Outcome.NONE, outcomeOf(null, "[Connected"))
    @Test fun unknownPrefixIsNone() = assertEquals(Outcome.NONE, outcomeOf(null, "[Maybe] x"))
    @Test fun nullAndBlankAreNone() {
        assertEquals(Outcome.NONE, outcomeOf(null, null))
        assertEquals(Outcome.NONE, outcomeOf("  ", "  "))
    }
    @Test fun junkAndCallbackParse() {
        assertEquals(Outcome.JUNK, outcomeOf(null, "[Junk] wrong number"))
        assertEquals(Outcome.CALLBACK_LATER, outcomeOf("Callback Later", null))
    }
}
