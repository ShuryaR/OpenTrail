package com.example

import com.example.data.repository.CrmRepository
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisitRepositoryTest {
    @Test fun visitTimeIsFormattedInTheGivenZone() {
        assertEquals("1970-01-01 00:00:00", CrmRepository.formatVisitTime(0L, TimeZone.getTimeZone("UTC")))
        assertEquals("1970-01-01 05:30:00", CrmRepository.formatVisitTime(0L, TimeZone.getTimeZone("Asia/Kolkata")))
    }

    @Test fun missingDoctypeSaysVisitsAreNotSetUp() {
        assertEquals("Visits are not set up in the CRM yet.", CrmRepository.visitErrorText(404, "Not found"))
    }

    @Test fun forbiddenMayBeAnExpiredSessionSoItSaysToSignInAgain() {
        val text = CrmRepository.visitErrorText(403, "Not permitted")
        assertTrue(text.contains("sign in", ignoreCase = true)); assertTrue(text.contains("Not permitted"))
    }

    @Test fun otherFailuresKeepTheirDetail() {
        assertTrue(CrmRepository.visitErrorText(500, "boom").contains("boom"))
    }

    @Test fun sinceFilterUsesTheVisitTimeFormat() {
        val f = CrmRepository.recentVisitFilters(1_000_000_000_000L, 14, TimeZone.getTimeZone("UTC"))
        assertEquals("[[\"visited_at\",\">=\",\"2001-08-26 01:46:40\"]]", f)
    }
}
