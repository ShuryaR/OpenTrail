package com.example

import com.example.visits.CheckInPhase
import com.example.visits.CheckInState
import com.example.visits.VisitDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInStateTest {
    private val fix = VisitDraft(13.08, 80.27, 12f)

    @Test fun canSaveOnlyWhenConfirming() {
        assertFalse(CheckInState().canSave())
        assertFalse(CheckInState().locating().canSave())
        assertTrue(CheckInState().locating().fixed(fix).canSave())
        assertFalse(CheckInState().locating().fixed(fix).saving().canSave()) // a second tap is ignored
        assertFalse(CheckInState().locating().fixed(fix).saving().saved().canSave())
    }

    @Test fun locationFailureReturnsToIdleWithTheMessage() {
        val s = CheckInState().locating().failed("Turn on location")
        assertEquals(CheckInPhase.IDLE, s.phase); assertEquals("Turn on location", s.message); assertNull(s.draft)
    }

    @Test fun saveFailureKeepsTheFixAndNoteForRetry() {
        val s = CheckInState().locating().fixed(fix).withNote("met owner").saving().failed("Not saved")
        assertEquals(CheckInPhase.CONFIRM, s.phase); assertEquals("met owner", s.draft?.note)
        assertEquals(13.08, s.draft?.latitude ?: 0.0, 0.0); assertTrue(s.canSave())
    }

    @Test fun noteKeepsTheCoordinates() {
        val s = CheckInState().fixed(fix).withNote("hi")
        assertEquals(80.27, s.draft?.longitude ?: 0.0, 0.0); assertEquals("hi", s.draft?.note)
    }

    @Test fun savedEndsInDoneAndDismissResets() {
        val done = CheckInState().fixed(fix).saving().saved()
        assertEquals(CheckInPhase.DONE, done.phase)
        assertEquals(CheckInState(), done.dismissed())
    }

    @Test fun blockedPermissionOffersSettingsAndDismissClearsIt() {
        val s = CheckInState().failed("Location is blocked", needsSettings = true)
        assertTrue(s.needsSettings); assertFalse(s.dismissed().needsSettings)
        assertFalse(CheckInState().failed("x").needsSettings)
    }
}
