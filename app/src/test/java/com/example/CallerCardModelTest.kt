package com.example

import com.example.callercard.CallerCardInput
import com.example.callercard.CardAction
import com.example.callercard.CardLastCall
import com.example.callercard.CardRowTone
import com.example.callercard.CardTask
import com.example.callercard.buildCallerCard
import com.example.callercard.formatMoney
import com.example.dashboard.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class CallerCardModelTest {
    private val zoneId = ZoneId.of("Asia/Kolkata")
    private val tz = TimeZone.getTimeZone(zoneId)
    private fun ms(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(zoneId).toInstant().toEpochMilli()
    private val now = ms(2026, 12, 8, 12, 0)

    private fun lead(
        lastCall: CardLastCall? = CardLastCall(ms(2026, 12, 7, 16, 10), 135, Outcome.INTERESTED),
        note: String = "Wants a demo on Friday",
        task: CardTask? = CardTask("Send pricing", "2026-12-08"),
        owner: String = "Venkat"
    ) = CallerCardInput(
        phone = "7904183832", known = true, displayName = "Anu", company = "Velantis Dermatology",
        kind = "Lead", status = "Contacted", dealValue = 0.0, currency = "", lastCall = lastCall,
        lastNote = note, nextTask = task, owner = owner, docType = "CRM Lead", docName = "CRM-LEAD-1"
    )

    private fun card(input: CallerCardInput) = buildCallerCard(input, now, tz)

    @Test fun knownLeadShowsAllRows() {
        val c = card(lead())
        assertEquals(listOf("Lead", "Contacted"), c.chips)
        assertEquals(listOf("Last call", "Last note", "Next follow-up", "Owner"), c.rows.map { it.label })
        assertEquals(CardAction.OPEN_RECORD, c.primary)
        assertEquals("AN", c.initials); assertEquals("Anu", c.title); assertEquals("Velantis Dermatology", c.subtitle)
    }

    @Test fun twoWordNameInitials() =
        assertEquals("RK", card(lead().copy(displayName = "Ravi Kumar")).initials)

    @Test fun emptyRowsAreHidden() {
        val c = card(lead(lastCall = null, note = "", task = null, owner = ""))
        assertTrue(c.rows.isEmpty())
    }

    @Test fun dealShowsValueRowFirst() {
        val c = card(lead().copy(kind = "Deal", dealValue = 120000.0, currency = "INR"))
        assertEquals("Deal value", c.rows.first().label)
        assertEquals("₹1,20,000", c.rows.first().text)
        assertEquals(CardRowTone.VALUE, c.rows.first().tone)
    }

    @Test fun zeroValueHasNoRowAndBlankCurrencyHasNoSymbol() {
        assertTrue(card(lead().copy(kind = "Deal", dealValue = 0.0, currency = "INR")).rows.none { it.label == "Deal value" })
        assertEquals("1,20,000", formatMoney(120000.0, ""))
    }

    @Test fun lastCallText() {
        assertEquals("Yesterday 4:10 PM, 02:15, Interested", card(lead()).rows.first { it.label == "Last call" }.text)
        val sameDay = lead(lastCall = CardLastCall(ms(2026, 12, 8, 9, 5), 135, Outcome.NONE))
        assertEquals("Today 9:05 AM, 02:15", card(sameDay).rows.first { it.label == "Last call" }.text)
        val older = lead(lastCall = CardLastCall(ms(2026, 12, 5, 16, 10), 135, Outcome.CONNECTED))
        assertEquals("3 days ago, 02:15, Connected", card(older).rows.first { it.label == "Last call" }.text)
        val unanswered = lead(lastCall = CardLastCall(ms(2026, 12, 8, 9, 5), 0, Outcome.NONE))
        assertEquals("Today 9:05 AM, not answered", card(unanswered).rows.first { it.label == "Last call" }.text)
    }

    @Test fun taskDueWording() {
        fun row(due: String) = card(lead(task = CardTask("Send pricing", due))).rows.first { it.label == "Next follow-up" }
        assertEquals("Send pricing, overdue 1 day", row("2026-12-07").text); assertEquals(CardRowTone.WARNING, row("2026-12-07").tone)
        assertEquals("Send pricing, overdue 3 days", row("2026-12-05").text)
        assertEquals("Send pricing, due today", row("2026-12-08").text); assertEquals(CardRowTone.NORMAL, row("2026-12-08").tone)
        assertEquals("Send pricing, due tomorrow", row("2026-12-09").text)
        assertEquals("Send pricing, due in 4 days", row("2026-12-12").text)
        assertEquals("Send pricing", row("").text)
    }

    @Test fun longNoteIsTruncated() {
        val text = card(lead(note = "x".repeat(200))).rows.first { it.label == "Last note" }.text
        assertEquals(91, text.length); assertTrue(text.endsWith("…"))
    }

    @Test fun unknownNumber() {
        val c = card(CallerCardInput(phone = "9876543210", known = false))
        assertEquals("New number", c.title); assertEquals("+91 98765 43210", c.subtitle)
        assertEquals(listOf("Not in your CRM"), c.chips)
        assertEquals(listOf("No lead, deal or contact has this number."), c.rows.map { it.text })
        assertEquals(CardAction.CREATE_LEAD, c.primary); assertEquals("?", c.initials)
    }

    @Test fun blankPhoneIsUnknownCaller() {
        val c = card(CallerCardInput(phone = "", known = false))
        assertEquals("Unknown caller", c.title); assertNull(c.primary); assertTrue(c.rows.isEmpty())
    }

    @Test fun numberWithoutDigitsIsUnknownCallerWithNoCreateLead() {
        val c = card(CallerCardInput(phone = "Private", known = false))
        assertEquals("Unknown caller", c.title); assertNull(c.primary)
    }

    @Test fun shortCodeOffersNoCreateLead() {
        val c = card(CallerCardInput(phone = "121", known = false))
        assertNull(c.primary)
    }

    @Test fun spokenReadsEveryRow() {
        val c = card(lead())
        assertTrue(c.spoken.contains("Anu"))
        c.rows.forEach { assertTrue(c.spoken.contains("${it.label}: ${it.text}")) }
    }

    @Test fun formatMoneyGrouping() {
        assertEquals("₹1,20,000", formatMoney(120000.0, "INR"))
        assertEquals("₹12,34,567", formatMoney(1234567.0, "INR"))
        assertEquals("₹999", formatMoney(999.0, "INR"))
        assertEquals("USD 1,200", formatMoney(1200.0, "USD"))
    }
}
