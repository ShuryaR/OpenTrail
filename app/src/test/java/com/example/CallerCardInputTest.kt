package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.callercard.assembleCallerCardInput
import com.example.dashboard.Outcome
import com.example.data.local.AppDatabase
import com.example.data.local.CallLogEntity
import com.example.data.local.DealEntity
import com.example.data.local.LeadEntity
import com.example.data.local.TaskEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallerCardInputTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }
    @After fun tearDown() = db.close()

    private fun lead(name: String = "L1", phone: String = "7904183832", modified: String = "2026-12-01", note: String = "") = LeadEntity(
        name = name, leadName = "Anu", organization = "Velantis", status = "Contacted", email = "", phone = "",
        mobileNo = phone, normalizedPhone = phone.takeLast(10), source = "", lastNote = note, modified = modified
    )
    private fun deal(phone: String = "7904183832") = DealEntity(
        name = "D1", dealTitle = "Velantis deal", organization = "Velantis", status = "Open", dealStage = "Proposal sent",
        dealValue = 120000.0, currency = "INR", phone = phone, normalizedPhone = phone.takeLast(10),
        contactName = "Ravi Kumar", lastNote = "", modified = "2026-12-02"
    )
    private fun log(at: Long, outcome: String? = null, note: String? = null, seconds: Int = 30) = CallLogEntity(
        phoneNumber = "+917904183832", normalizedPhone = "7904183832", direction = "INCOMING", durationSeconds = seconds,
        timestampMs = at, disposition = outcome, note = note
    )
    private fun task(name: String, due: String, done: Boolean = false, doc: String = "L1") = TaskEntity(
        name = name, title = "Task $name", description = "", status = if (done) "Done" else "Open", priority = "Medium",
        dueDate = due, referenceDoctype = "CRM Lead", referenceDocname = doc, contactName = "", phone = "",
        normalizedPhone = "", isCompleted = done
    )

    private fun input(phone: String?) = runBlocking {
        assembleCallerCardInput(phone, db.leadDao(), db.dealDao(), db.contactDao(), db.callLogDao(), db.taskDao())
    }

    @Test fun unknownNumberIsNotKnown() { val i = input("9000000000"); assertFalse(i.known); assertEquals("9000000000", i.phone) }

    @Test fun blankPhone() { val i = input(null); assertFalse(i.known); assertEquals("", i.phone) }

    @Test fun leadMatchFillsHeader() = runBlocking {
        db.leadDao().upsertAll(listOf(lead()))
        val i = input("+91 79041 83832")
        assertTrue(i.known); assertEquals("Anu", i.displayName); assertEquals("Velantis", i.company)
        assertEquals("Lead", i.kind); assertEquals("Contacted", i.status); assertEquals("CRM Lead", i.docType); assertEquals("L1", i.docName)
    }

    @Test fun dealWinsOverLead() = runBlocking {
        db.leadDao().upsertAll(listOf(lead())); db.dealDao().upsertAll(listOf(deal()))
        val i = input("7904183832")
        assertEquals("Deal", i.kind); assertEquals("Ravi Kumar", i.displayName); assertEquals("Proposal sent", i.status)
        assertEquals(120000.0, i.dealValue, 0.0); assertEquals("INR", i.currency); assertEquals("CRM Deal", i.docType)
    }

    @Test fun newestLeadWinsATie() = runBlocking {
        db.leadDao().upsertAll(listOf(lead("OLD", modified = "2026-11-01"), lead("NEW", modified = "2026-12-05")))
        assertEquals("NEW", input("7904183832").docName)
    }

    @Test fun lastCallComesFromNewestLog() = runBlocking {
        db.leadDao().upsertAll(listOf(lead()))
        db.callLogDao().insertAll(listOf(log(1_000, "Busy"), log(2_000, "Interested", seconds = 75)))
        val c = input("7904183832").lastCall!!
        assertEquals(2_000L, c.timestampMs); assertEquals(75, c.durationSeconds); assertEquals(Outcome.INTERESTED, c.outcome)
    }

    @Test fun noLogsMeansNoLastCall() = runBlocking {
        db.leadDao().upsertAll(listOf(lead())); assertNull(input("7904183832").lastCall)
    }

    @Test fun lastNoteComesFromLastCallThenLeadNote() = runBlocking {
        db.leadDao().upsertAll(listOf(lead(note = "lead note")))
        assertEquals("lead note", input("7904183832").lastNote)
        db.callLogDao().insertAll(listOf(log(2_000, note = "call note")))
        assertEquals("call note", input("7904183832").lastNote)
    }

    @Test fun nextTaskIsEarliestOpenWithBlankLast() = runBlocking {
        db.leadDao().upsertAll(listOf(lead()))
        db.taskDao().upsertAll(listOf(task("a", "2026-12-20"), task("b", "2026-12-10"), task("c", "2026-12-01", done = true), task("d", ""), task("e", "2026-12-09", doc = "OTHER")))
        val t = input("7904183832").nextTask
        assertNotNull(t); assertEquals("Task b", t!!.title); assertEquals("2026-12-10", t.dueDate)
    }
}
