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
}
