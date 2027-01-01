package com.example

import com.example.data.remote.readProblem
import com.example.data.remote.readWithRetry
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class RetryTest {
    private var reads = 0
    private fun refused(code: Int): Response<String> = Response.error(code, ResponseBody.create(null, ""))

    private suspend fun read(vararg answers: () -> Response<String>) =
        readWithRetry(listOf(0, 0)) { answers[minOf(reads++, answers.size - 1)]() }

    @Test fun aBriefFailureIsNotSeen() = runBlocking<Unit> {
        assertEquals("ok", read({ refused(502) }, { throw IOException("dropped") }, { Response.success("ok") }).body())
        assertEquals(3, reads)
    }

    @Test fun aLastingFailureComesThrough() = runBlocking<Unit> {
        assertEquals(503, read({ refused(503) }).code())
        assertEquals(3, reads)
    }

    @Test fun aRefusalIsNotRepeated() = runBlocking<Unit> {
        assertEquals(403, read({ refused(403) }).code())
        assertEquals(1, reads)
    }

    @Test fun aTimeoutIsNotWaitedForAgain() = runBlocking<Unit> {
        assertTrue(runCatching { read({ throw java.net.SocketTimeoutException() }) }.isFailure)
        assertEquals(1, reads)
    }

    @Test fun theReasonIsNamed() {
        assertTrue(readProblem("call logs", 429).contains("busy (HTTP 429)"))
        assertTrue(readProblem("call logs", 403).contains("Sign in again"))
        assertTrue(readProblem("call logs", null).contains("internet"))
    }
}
