package com.example.update

import com.squareup.moshi.Moshi
import java.net.HttpURLConnection
import java.net.URL

data class UpdateInfo(val version: String, val pageUrl: String)

private const val DAY_MS = 24L * 3600_000
private const val MAX_BODY_CHARS = 262_144
private const val LATEST_URL = "https://api.github.com/repos/ShuryaR/OpenTrail/releases/latest"

/** "v1.1.1" or "1.1.1" as numbers; null for anything with a suffix (-rc1), fewer than two parts, or non-numbers. */
fun parseVersion(text: String): List<Int>? {
    val parts = text.trim().removePrefix("v").removePrefix("V").split('.')
    if (parts.size < 2) return null
    val nums = parts.map { it.toIntOrNull() ?: return null }
    return nums.takeIf { n -> n.all { it >= 0 } }
}

/** True only when both versions parse and [latest] is greater, comparing number by number. */
fun isNewer(current: String, latest: String): Boolean {
    val a = parseVersion(current) ?: return false
    val b = parseVersion(latest) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return y > x
    }
    return false
}

/** The update offered by a GitHub "latest release" response, or null (same/older, draft, pre-release, error body). */
fun updateFromReleaseJson(json: String, currentVersion: String): UpdateInfo? {
    val map = runCatching {
        @Suppress("UNCHECKED_CAST")
        Moshi.Builder().build().adapter(Map::class.java).fromJson(json) as? Map<String, Any?>
    }.getOrNull() ?: return null
    if (map["draft"] == true || map["prerelease"] == true) return null
    val tag = map["tag_name"] as? String ?: return null
    val page = map["html_url"] as? String ?: return null
    if (!page.startsWith("https://github.com/")) return null
    return if (isNewer(currentVersion, tag)) UpdateInfo(tag.trim().removePrefix("v").removePrefix("V"), page) else null
}

/** At most one check a day. A last check that lies in the future (the clock moved) counts as due. */
fun shouldCheck(lastCheckMs: Long, nowMs: Long): Boolean = lastCheckMs > nowMs || nowMs - lastCheckMs >= DAY_MS

/** Asks GitHub for the latest release. Every failure (offline, rate limit, bad body) returns null. Call off the main thread. */
fun fetchLatestUpdate(currentVersion: String): UpdateInfo? = runCatching {
    val conn = (URL(LATEST_URL).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 10_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "OpenTrail-update-check") // no device details
    }
    try {
        if (conn.responseCode != 200) null
        else updateFromReleaseJson(conn.inputStream.bufferedReader().use { r -> CharArray(MAX_BODY_CHARS).let { buf -> String(buf, 0, maxOf(r.read(buf), 0)) } }, currentVersion)
    } finally {
        conn.disconnect()
    }
}.getOrNull()
