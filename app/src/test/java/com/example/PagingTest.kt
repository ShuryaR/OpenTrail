package com.example

import com.example.data.remote.fetchAllPages
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagingTest {
    private fun rows(from: Int, count: Int) = List(count) { mapOf<String, Any?>("name" to "r${from + it}") }

    @Test fun readsEveryPageNotJustTheFirst() = runBlocking {
        val all = rows(0, 250)
        val r = fetchAllPages(pageSize = 100, maxRows = 1000) { start, limit -> all.drop(start).take(limit) }!!
        assertEquals(250, r.rows.size); assertFalse(r.truncated)
    }

    @Test fun firstPageFailureIsNull() = runBlocking {
        assertNull(fetchAllPages(pageSize = 100, maxRows = 1000) { _, _ -> null })
    }

    @Test fun laterPageFailureKeepsRowsButIsMarkedTruncated() = runBlocking {
        val r = fetchAllPages(pageSize = 100, maxRows = 1000) { start, _ -> if (start == 0) rows(0, 100) else null }!!
        assertEquals(100, r.rows.size); assertTrue(r.truncated)
    }

    @Test fun hittingTheRowCapIsMarkedTruncated() = runBlocking {
        val r = fetchAllPages(pageSize = 100, maxRows = 300) { start, limit -> rows(start, limit) }!!
        assertEquals(300, r.rows.size); assertTrue(r.truncated)
    }

    @Test fun exactlyFullLastPageIsNotTruncated() = runBlocking {
        val all = rows(0, 200)
        val r = fetchAllPages(pageSize = 100, maxRows = 1000) { start, limit -> all.drop(start).take(limit) }!!
        assertEquals(200, r.rows.size); assertFalse(r.truncated)
    }
}
