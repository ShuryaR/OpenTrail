package com.example

import com.example.data.local.LeadEntity
import com.example.queue.duplicateLeads
import com.example.queue.linkableDuplicate
import org.junit.Assert.assertEquals
import org.junit.Test

class DuplicateGuardTest {
    private fun lead(name: String, mobile: String, phone: String = "", status: String = "New") = LeadEntity(
        name = name, leadName = name, organization = "", status = status, email = "", phone = phone, mobileNo = mobile,
        normalizedPhone = "", source = "", lastNote = "", modified = ""
    )

    @Test fun theSameNumberWrittenDifferentlyIsADuplicate() {
        val leads = listOf(lead("a", "+91 98765 43210"), lead("b", "09876543210"), lead("c", "9123456780"))
        assertEquals(listOf("a", "b"), duplicateLeads("98765-43210", leads).map { it.name })
    }

    @Test fun thePhoneFieldCountsToo() {
        assertEquals(listOf("a"), duplicateLeads("9876543210", listOf(lead("a", "", phone = "+919876543210"))).map { it.name })
    }

    @Test fun shortOrBlankNumbersMatchNothing() {
        val leads = listOf(lead("a", "121"), lead("b", ""))
        assertEquals(0, duplicateLeads("121", leads).size); assertEquals(0, duplicateLeads("", leads).size)
    }

    @Test fun anOpenLeadIsListedBeforeADisqualifiedOne() {
        val leads = listOf(lead("dq", "9876543210", status = "Disqualified"), lead("open", "9876543210", status = "Warm"))
        assertEquals(listOf("open", "dq"), duplicateLeads("9876543210", leads).map { it.name })
    }

    @Test fun aDisqualifiedLeadIsNotLinkedAutomatically() {
        val only = listOf(lead("dq", "9876543210", status = "Disqualified"))
        assertEquals(null, linkableDuplicate("9876543210", only))
        assertEquals("open", linkableDuplicate("9876543210", only + lead("open", "9876543210", status = "Warm"))?.name)
    }
}
