package com.example

import com.example.cardscan.ScannedCard
import com.example.data.repository.CrmRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLeadPayloadTest {
    private val full = ScannedCard(
        firstName = "Anu", lastName = "Menon", company = "Velantis Dermatology", jobTitle = "Senior Dermatologist",
        phones = listOf("98765 43210"), email = "anu@velantis.in", website = "www.velantis.in"
    )

    @Test fun fullCardPayload() {
        val p = CrmRepository.leadPayloadForCard(full)
        assertEquals("Anu", p["first_name"]); assertEquals("Menon", p["last_name"])
        assertEquals("+919876543210", p["mobile_no"]); assertEquals("anu@velantis.in", p["email"])
        assertEquals("Velantis Dermatology", p["organization"]); assertEquals("Senior Dermatologist", p["job_title"])
        assertEquals("www.velantis.in", p["website"])
        assertFalse(p.containsKey("source")) // "Visiting card" is not a CRM Lead Source on the live CRM
        assertEquals("New", p["status"])
        assertFalse(p.containsKey("phone"))
    }

    @Test fun secondPhoneGoesToPhoneField() {
        val p = CrmRepository.leadPayloadForCard(full.copy(phones = listOf("98765 43210", "044 2345 6789")))
        assertEquals("+919876543210", p["mobile_no"]); assertEquals("+914423456789", p["phone"])
    }

    @Test fun blankValuesAreOmitted() {
        val p = CrmRepository.leadPayloadForCard(ScannedCard(firstName = "Anu"))
        assertFalse(p.containsKey("mobile_no")); assertFalse(p.containsKey("email"))
        assertFalse(p.containsKey("last_name")); assertFalse(p.containsKey("organization"))
    }

    @Test fun needsANameOrCompany() {
        assertTrue(CrmRepository.canCreateLeadFromCard(ScannedCard(firstName = "Anu")))
        assertTrue(CrmRepository.canCreateLeadFromCard(ScannedCard(company = "Acme")))
        assertFalse(CrmRepository.canCreateLeadFromCard(ScannedCard(phones = listOf("9876543210"))))
    }
}
