package com.example

import com.example.dashboard.Outcome
import com.example.dashboard.dashRecordFromRow
import com.example.dashboard.callTimeText
import com.example.dashboard.dashCallFromRow
import com.example.dashboard.isManagerRole
import com.example.dashboard.rolesFromUserDoc
import com.example.data.repository.CrmRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashboardFiltersTest {
    @Test fun filtersWithOwnerHaveBothClauses() {
        val f = CrmRepository.dashboardFilters("creation", "2026-10-07", "lead_owner", "a@b.com")
        assertTrue(f.contains("[\"creation\",\">=\",\"2026-10-07\"]"))
        assertTrue(f.contains("[\"lead_owner\",\"=\",\"a@b.com\"]"))
    }

    @Test fun filtersWithoutOwnerOnlyDateClause() {
        assertEquals("[[\"creation\",\">=\",\"2026-10-07\"]]", CrmRepository.dashboardFilters("creation", "2026-10-07"))
    }

    @Test fun ownerValueIsEscaped() {
        val f = CrmRepository.dashboardFilters("creation", "2026-10-07", "lead_owner", "a\"b\\c")
        assertTrue(f.contains("a\\\"b\\\\c"))
    }

    @Test fun outgoingCallIsAttributedToCaller() {
        val c = dashCallFromRow(mapOf("name" to "CALL-1", "id" to "onebook-1-5", "type" to "Outgoing", "status" to "Completed",
            "duration" to 42.0, "caller" to "a@x.com", "receiver" to "", "owner" to "boss@x.com", "note" to "[Interested] ok"), 1000L)!!
        assertEquals("a@x.com", c.agent); assertTrue(c.outgoing); assertFalse(c.missed)
        assertEquals(42, c.durationSeconds); assertEquals("onebook-1-5", c.id)
    }

    @Test fun incomingCallIsAttributedToReceiverAndNoAnswerIsMissed() {
        val c = dashCallFromRow(mapOf("name" to "CALL-2", "type" to "Incoming", "status" to "No Answer",
            "caller" to "", "receiver" to "r@x.com"), 1000L)!!
        assertEquals("r@x.com", c.agent); assertFalse(c.outgoing); assertTrue(c.missed); assertEquals("CALL-2", c.id)
    }

    @Test fun blankCallerReceiverFallsBackToOwnerThenBlank() {
        assertEquals("o@x.com", dashCallFromRow(mapOf("name" to "C", "type" to "Outgoing", "owner" to "o@x.com"), 1L)!!.agent)
        assertEquals("", dashCallFromRow(mapOf("name" to "C", "type" to "Outgoing"), 1L)!!.agent)
    }

    @Test fun rowWithoutNameOrIdIsSkipped() = assertNull(dashCallFromRow(mapOf("type" to "Outgoing"), 1L))

    @Test fun recordUsesOwnerFieldThenFallsBackToOwner() {
        assertEquals("l@x.com", dashRecordFromRow(mapOf("lead_owner" to "l@x.com", "owner" to "o@x.com"), "lead_owner", 5L).agent)
        assertEquals("o@x.com", dashRecordFromRow(mapOf("owner" to "o@x.com"), "lead_owner", 5L).agent)
        assertNotNull(dashRecordFromRow(emptyMap(), "deal_owner", 5L))
    }

    @Test fun managerRoles() {
        assertTrue(isManagerRole(listOf("Sales User", "Sales Manager")))
        assertTrue(isManagerRole(listOf("System Manager")))
        assertFalse(isManagerRole(listOf("Sales User", "Guest")))
        assertFalse(isManagerRole(emptyList()))
    }

    @Test fun rolesAreReadFromTheUserDocument() {
        val doc = mapOf("name" to "a@x.com", "roles" to listOf(mapOf("role" to "Sales User"), mapOf("role" to "Sales Manager")))
        assertEquals(listOf("Sales User", "Sales Manager"), rolesFromUserDoc(doc))
        assertEquals(emptyList<String>(), rolesFromUserDoc(mapOf("name" to "a@x.com")))
        assertEquals(emptyList<String>(), rolesFromUserDoc(mapOf("roles" to "not a list")))
    }

    @Test fun outcomeComesFromTheLinkedNoteTitle() {
        val row = mapOf("name" to "C1", "type" to "Outgoing", "caller" to "a@x.com", "note" to "note-1")
        assertEquals(Outcome.INTERESTED, dashCallFromRow(row, 1L, mapOf("note-1" to "Interested"))!!.outcome)
        assertEquals(Outcome.NONE, dashCallFromRow(row, 1L, mapOf("other" to "Interested"))!!.outcome)
        assertEquals(Outcome.NONE, dashCallFromRow(row, 1L)!!.outcome)
    }

    @Test fun noteDocnameIsNeverParsedAsAnOutcome() {
        val row = mapOf("name" to "C1", "type" to "Outgoing", "note" to "[Interested] pasted")
        assertEquals(Outcome.NONE, dashCallFromRow(row, 1L)!!.outcome)
    }

    @Test fun callTimeUsesStartTimeNotUploadTime() {
        assertEquals("2026-12-06 23:50:00", callTimeText(mapOf("start_time" to "2026-12-06 23:50:00", "creation" to "2026-12-07 08:00:00")))
        assertEquals("2026-12-07 08:00:00", callTimeText(mapOf("creation" to "2026-12-07 08:00:00")))
    }

    @Test fun leadOwnedByMeButAssignedToSomeoneElseIsNotMine() {
        // The own view also fetches rows by `owner`; attribution must still follow lead_owner first.
        val r = dashRecordFromRow(mapOf("lead_owner" to "other@x.com", "owner" to "me@x.com"), "lead_owner", 5L)
        assertEquals("other@x.com", r.agent)
    }
}
