package com.example

import com.example.callercard.CallerCardModel
import com.example.callercard.CardAction
import com.example.callercard.CardRow
import com.example.callercard.CardRowTone
import com.example.callercard.callerCardFromJson
import com.example.callercard.toJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallerCardJsonTest {
    private val model = CallerCardModel(
        initials = "AN", title = "Anu \"The\" Buyer", subtitle = "Velantis", chips = listOf("Lead", "Contacted"),
        rows = listOf(
            CardRow("Last call", "Today 9:05 AM, 02:15, Interested"),
            CardRow("Next follow-up", "Send pricing, overdue 1 day", CardRowTone.WARNING)
        ),
        primary = CardAction.OPEN_RECORD, spoken = "Anu. Lead."
    )

    @Test fun roundTrip() = assertEquals(model, callerCardFromJson(model.toJson()))
    @Test fun roundTripWithoutPrimary() = model.copy(primary = null).let { assertEquals(it, callerCardFromJson(it.toJson())) }
    @Test fun malformedIsNull() { assertNull(callerCardFromJson("not json")); assertNull(callerCardFromJson("")) }
}
