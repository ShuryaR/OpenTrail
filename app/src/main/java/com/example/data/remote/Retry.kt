package com.example.data.remote

import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.delay
import retrofit2.Response

private val WAITS_MS = listOf(500L, 1_500L, 4_000L)

/** Busy, restarting or briefly unreachable. Anything else would be refused again just the same. */
internal fun isPassing(code: Int): Boolean = code == 429 || code in 500..599

/** For reads only. Tries again after a passing failure; the last answer, or the last connection error, comes through. */
suspend fun <T> readWithRetry(waitsMs: List<Long> = WAITS_MS, read: suspend () -> Response<T>): Response<T> {
    for (wait in waitsMs) {
        try {
            val response = read()
            if (!isPassing(response.code())) return response
        } catch (e: SocketTimeoutException) {
            throw e // Already waited long enough.
        } catch (e: IOException) {
            // Mobile data drops for a moment; the next try usually works.
        }
        delay(wait)
    }
    return read()
}

/** Why a list could not be read, in words for the rep. [code] is null when there was no answer at all. */
fun readProblem(what: String, code: Int?): String = when {
    code == null -> "Could not load $what. Check the internet connection."
    code == 401 || code == 403 -> "Could not load $what. The CRM refused (HTTP $code). Sign in again if this stays."
    isPassing(code) -> "Could not load $what. The CRM is busy (HTTP $code). Try again in a minute."
    else -> "Could not load $what (HTTP $code)."
}
