package com.example

import com.example.data.local.CallLogEntity
import com.example.data.local.LeadEntity
import com.example.data.local.TaskEntity
import com.example.queue.QueueReason
import com.example.queue.nextToCall
import java.text.SimpleDateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class NextToCallTest {
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    private val now = fmt.parse("2026-12-10 12:00:00")!!.time
    private fun ms(s: String) = fmt.parse(s)!!.time

    private fun lead(name: String, status: String, modified: String, phone: String = "9876543210") = LeadEntity(
        name = name, leadName = "L $name", organization = "", status = status, email = "", phone = phone, mobileNo = phone,
        normalizedPhone = phone, source = "", lastNote = "", modified = modified
    )

    private fun call(lead: String?, phone: String, at: String, dir: String = "OUTGOING") = CallLogEntity(
        phoneNumber = phone, normalizedPhone = phone, direction = dir, durationSeconds = 10, timestampMs = ms(at),
        referenceDocname = lead
    )

    private fun task(lead: String) = TaskEntity("t$lead", "CB", "", "Todo", "Medium", "2026-12-10 00:00:00", "CRM Lead", lead, "", "", "", false)

    private fun run(leads: List<LeadEntity>, calls: List<CallLogEntity> = emptyList(), tasks: List<TaskEntity> = emptyList(), limit: Int = 5) =
        nextToCall(leads, calls, tasks, now, limit)

    @Test fun anUncalledNewLeadOlderThanTwoHoursIsQueued() {
        val r = run(listOf(lead("A", "New", "2026-12-10 08:00:00")))
        assertEquals(listOf("A"), r.map { it.leadName }); assertEquals(QueueReason.NEW_UNCALLED, r[0].reason)
    }

    @Test fun aFreshNewLeadIsLeftAloneForTwoHours() {
        assertEquals(0, run(listOf(lead("A", "New", "2026-12-10 10:30:00"))).size)
    }

    @Test fun aNewLeadAlreadyCalledIsNotQueuedAsUncalled() {
        val l = lead("A", "New", "2026-12-09 08:00:00")
        assertEquals(0, run(listOf(l), listOf(call("A", "x", "2026-12-09 09:00:00"))).size)
    }

    @Test fun aCallMatchedOnlyByPhoneCounts() {
        val l = lead("A", "New", "2026-12-09 08:00:00", phone = "9876543210")
        assertEquals(0, run(listOf(l), listOf(call(null, "+91 98765 43210", "2026-12-09 09:00:00"))).size)
    }

    @Test fun anIncomingCallDoesNotCountAsAnAttempt() {
        val l = lead("A", "New", "2026-12-09 08:00:00")
        assertEquals(1, run(listOf(l), listOf(call("A", "9876543210", "2026-12-09 09:00:00", dir = "INCOMING"))).size)
    }

    @Test fun aWarmLeadQuietForAWeekIsQueuedButARecentOneIsNot() {
        val quiet = lead("Q", "Warm", "2026-11-01 00:00:00")
        val recent = lead("R", "Warm", "2026-11-01 00:00:00", phone = "9123456780")
        val calls = listOf(call("R", "9123456780", "2026-12-08 10:00:00"))
        val r = run(listOf(quiet, recent), calls)
        assertEquals(listOf("Q"), r.map { it.leadName }); assertEquals(QueueReason.HOT_QUIET, r[0].reason)
    }

    @Test fun aLeadWithADueCallTaskIsQueuedAsFollowUp() {
        val l = lead("F", "Connected", "2026-12-01 00:00:00")
        val r = run(listOf(l), tasks = listOf(task("F")))
        assertEquals(QueueReason.FOLLOW_UP_DUE, r.single().reason)
    }

    @Test fun orderIsNewThenFollowUpThenHotQuiet_andOldestNewFirst() {
        val leads = listOf(
            lead("hot", "Qualified", "2026-10-01 00:00:00", "9000000001"),
            lead("fu", "Connected", "2026-12-01 00:00:00", "9000000002"),
            lead("newB", "New", "2026-12-10 09:00:00", "9000000003"),
            lead("newA", "New", "2026-12-09 09:00:00", "9000000004")
        )
        assertEquals(listOf("newA", "newB", "fu", "hot"), run(leads, tasks = listOf(task("fu"))).map { it.leadName })
    }

    @Test fun disqualifiedAndPhonelessLeadsAreSkipped() {
        assertEquals(0, run(listOf(lead("D", "Disqualified", "2026-10-01 00:00:00"), lead("P", "New", "2026-12-01 00:00:00", phone = ""))).size)
    }

    @Test fun anUnreadableDateIsNotQueuedAsNew() {
        assertEquals(0, run(listOf(lead("A", "New", "garbage"))).size)
    }

    @Test fun aLeadAppearsOnceAndTheLimitApplies() {
        val l = lead("X", "New", "2026-12-01 00:00:00")
        assertEquals(1, run(listOf(l), tasks = listOf(task("X"))).size)
        val many = (1..8).map { lead("L$it", "New", "2026-12-01 00:00:00", "900000000$it") }
        assertEquals(3, run(many, limit = 3).size)
    }

    // review fixes
    @Test fun anOldNewLeadIsNotTreatedAsSpeedToLead() {
        // modified 3 months ago: stale, not "new"
        assertEquals(0, run(listOf(lead("A", "New", "2026-09-01 08:00:00"))).size)
    }

    @Test fun everyReasonKeepsASlotEvenWhenNewLeadsAreMany() {
        val news = (1..6).map { lead("N$it", "New", "2026-12-09 0$it:00:00", "90000000$it".padEnd(10, '0')) }
        val fu = lead("FU", "Connected", "2026-12-01 00:00:00", "9111111111")
        val hot = lead("HOT", "Warm", "2026-10-01 00:00:00", "9222222222")
        val r = run(news + fu + hot, tasks = listOf(task("FU")), limit = 3).map { it.reason }.toSet()
        assertEquals(setOf(QueueReason.NEW_UNCALLED, QueueReason.FOLLOW_UP_DUE, QueueReason.HOT_QUIET), r)
    }

    @Test fun twoLeadsSharingANumberShowOnce() {
        val a = lead("A", "New", "2026-12-09 08:00:00", "9876543210")
        val b = lead("B", "New", "2026-12-09 09:00:00", "9876543210")
        assertEquals(1, run(listOf(a, b)).size)
    }

    @Test fun aShortMobileFallsBackToAValidPhone() {
        val l = lead("A", "New", "2026-12-09 08:00:00", phone = "9876543210").copy(mobileNo = "12345")
        assertEquals(1, run(listOf(l)).size)
    }
}
