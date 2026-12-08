package com.example

import com.example.data.repository.CrmRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateLeadPayloadTest {
    @Test fun payloadUsesDisplayNumberAndDialableMobile() {
        val p = CrmRepository.leadPayloadForNumber("7904183832")
        assertEquals("+91 79041 83832", p["first_name"])
        assertEquals("+917904183832", p["mobile_no"])
        assertEquals("New", p["status"])
    }

    @Test fun alreadyDialableNumberKeepsItsCountryCode() =
        assertEquals("+14155550123", CrmRepository.leadPayloadForNumber("+1 415 555 0123")["mobile_no"])

    @Test fun blankAndShortNumbersCannotBecomeLeads() {
        assertFalse(CrmRepository.canCreateLeadFor(""))
        assertFalse(CrmRepository.canCreateLeadFor("  "))
        assertFalse(CrmRepository.canCreateLeadFor("123"))
        assertFalse(CrmRepository.canCreateLeadFor("*123#"))
        assertTrue(CrmRepository.canCreateLeadFor("7904183832"))
    }
}
