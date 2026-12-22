package com.example

import com.example.data.remote.str
import org.junit.Assert.assertEquals
import org.junit.Test

class FrappeRowTest {
    @Test fun numericNamesKeepTheirCrmForm() {
        assertEquals("12671", mapOf<String, Any?>("name" to 12671.0).str("name"))
        assertEquals("9876543210", mapOf<String, Any?>("phone" to 9876543210.0).str("phone"))
        assertEquals("1.5", mapOf<String, Any?>("value" to 1.5).str("value"))
        assertEquals("CRM-LEAD-1", mapOf<String, Any?>("name" to null, "id" to " CRM-LEAD-1 ").str("name", "id"))
    }
}
