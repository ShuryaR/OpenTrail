package com.example

import com.example.cardscan.CardField
import com.example.cardscan.CardScanState
import com.example.cardscan.ScanMode
import com.example.cardscan.ScannedCard
import com.example.data.repository.LeadMatch
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardScanStateTest {
    private val match = LeadMatch("L1", "Anu Menon", "Velantis", "New")

    @Test fun createNeedsANameOrCompany() {
        assertFalse(CardScanState().canSave())
        assertTrue(CardScanState(card = ScannedCard(firstName = "Anu")).canSave())
    }

    @Test fun attachNeedsASelectedLead() {
        val s = CardScanState(mode = ScanMode.ATTACH, matches = listOf(match))
        assertFalse(s.canSave())
        assertTrue(s.copy(selected = "L1").canSave())
    }

    @Test fun cannotSaveWhileBusy() {
        assertFalse(CardScanState(card = ScannedCard(firstName = "Anu"), busy = true).canSave())
    }

    @Test fun secondPhotoIsAppended() {
        val s = CardScanState().withPhoto(File("a.jpg")).withPhoto(File("b.jpg"))
        assertEquals(2, s.photos.size)
    }

    @Test fun editingOneFieldKeepsTheRest() {
        val s = CardScanState(card = ScannedCard(firstName = "Anu", company = "Velantis"))
            .withField(CardField.COMPANY, "Velantis Derma")
        assertEquals("Anu", s.card.firstName); assertEquals("Velantis Derma", s.card.company)
    }

    @Test fun phonesAreEditedAsOneCommaSeparatedField() {
        val s = CardScanState().withField(CardField.PHONES, "98765 43210, 044 2345 6789")
        assertEquals(listOf("98765 43210", "044 2345 6789"), s.card.phones)
    }

    @Test fun pendingUploadsSkipPhotosAlreadyAttached() {
        val s = CardScanState().withPhoto(File("a.jpg")).withPhoto(File("b.jpg")).markUploaded(0)
        assertEquals(listOf(1), s.pendingUploadIndexes())
    }

    @Test fun existingRecordSwitchesToAttachWithItPreselected() {
        val deal = LeadMatch("DEAL-1", "Anu Menon", "Velantis", "Open", doctype = "CRM Deal")
        val s = CardScanState(card = ScannedCard(firstName = "Anu")).withPhoto(File("a.jpg")).existingFound(deal)
        assertEquals(ScanMode.ATTACH, s.mode); assertEquals("DEAL-1", s.selected)
        assertEquals("CRM Deal", s.selectedMatch()?.doctype)
        assertEquals(1, s.photos.size); assertEquals("Anu", s.card.firstName)
        assertTrue(s.message!!.contains("already"))
    }

    @Test fun oldCardPhotosAreSwept() {
        val dir = java.nio.file.Files.createTempDirectory("cards").toFile()
        val old = File(dir, "old.jpg").apply { writeText("x"); setLastModified(1_000L) }
        val fresh = File(dir, "new.jpg").apply { writeText("x"); setLastModified(99_000_000L) }
        val stale = com.example.cardscan.staleCardFiles(listOf(old, fresh), nowMs = 100_000_000L, maxAgeMs = 86_400_000L)
        assertEquals(listOf(old), stale)
    }
}
