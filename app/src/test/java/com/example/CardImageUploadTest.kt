package com.example

import com.example.data.repository.CrmRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class CardImageUploadTest {
    @Test fun fileNameUsesLeadAndSide() {
        assertEquals("card-CRM-LEAD-2026-00012-1.jpg", CrmRepository.cardImageFileName("CRM-LEAD-2026-00012", 0))
        assertEquals("card-CRM-LEAD-2026-00012-2.jpg", CrmRepository.cardImageFileName("CRM-LEAD-2026-00012", 1))
    }

    @Test fun fileNameIsSanitised() {
        assertEquals("card-a-b-c-1.jpg", CrmRepository.cardImageFileName("a b/c", 0))
    }

    @Test fun uploadFieldsAttachPrivatelyToTheRecord() {
        val f = CrmRepository.recordUploadFields("CRM Lead", "L1")
        assertEquals("1", f["is_private"]); assertEquals("CRM Lead", f["doctype"]); assertEquals("L1", f["docname"])
    }
}
