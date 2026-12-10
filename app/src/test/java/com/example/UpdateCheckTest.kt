package com.example

import com.example.update.isNewer
import com.example.update.parseVersion
import com.example.update.shouldCheck
import com.example.update.updateFromReleaseJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    @Test fun parsesPlainAndPrefixedVersions() {
        assertEquals(listOf(1, 1, 1), parseVersion("v1.1.1"))
        assertEquals(listOf(1, 2), parseVersion("1.2"))
    }

    @Test fun rejectsSuffixesAndGarbage() {
        assertNull(parseVersion("v1.1.1-rc1")); assertNull(parseVersion("latest")); assertNull(parseVersion("1")); assertNull(parseVersion(""))
    }

    @Test fun comparesNumericallyNotAsText() {
        assertTrue(isNewer("1.1.9", "v1.1.10")); assertTrue(isNewer("1.1.9", "1.2"))
        assertFalse(isNewer("1.1.1", "v1.1.1")); assertFalse(isNewer("1.2.0", "1.1.9"))
        assertFalse(isNewer("1.1.1", "nonsense")); assertFalse(isNewer("dev", "1.1.1"))
    }

    @Test fun anUpdateComesFromTheLatestReleaseJson() {
        val json = """{"tag_name":"v1.2.0","html_url":"https://github.com/ShuryaR/OpenTrail/releases/tag/v1.2.0","prerelease":false,"draft":false}"""
        val info = updateFromReleaseJson(json, "1.1.1")
        assertEquals("1.2.0", info?.version); assertEquals("https://github.com/ShuryaR/OpenTrail/releases/tag/v1.2.0", info?.pageUrl)
    }

    @Test fun noUpdateWhenSameOlderPrereleaseDraftOrBroken() {
        assertNull(updateFromReleaseJson("""{"tag_name":"v1.1.1","html_url":"u"}""", "1.1.1"))
        assertNull(updateFromReleaseJson("""{"tag_name":"v1.3.0","html_url":"u","prerelease":true}""", "1.1.1"))
        assertNull(updateFromReleaseJson("""{"tag_name":"v1.3.0","html_url":"u","draft":true}""", "1.1.1"))
        assertNull(updateFromReleaseJson("not json", "1.1.1"))
        assertNull(updateFromReleaseJson("""{"message":"API rate limit exceeded"}""", "1.1.1"))
    }

    @Test fun onlyChecksOncePerDay() {
        val day = 24L * 3600_000
        assertTrue(shouldCheck(0L, 10 * day)); assertTrue(shouldCheck(5 * day, 6 * day))
        assertFalse(shouldCheck(5 * day, 5 * day + day - 1))
        assertTrue(shouldCheck(9 * day, 5 * day)) // a last check in the future (clock changed) is due
    }
}
