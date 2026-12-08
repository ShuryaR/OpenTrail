package com.example.visits

import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** A place fix taken on the phone, plus the agent's note, before it is saved as a visit. */
data class VisitDraft(val latitude: Double, val longitude: Double, val accuracyM: Float, val note: String = "")

/** A saved `Customer Visit`. */
data class Visit(
    val name: String,
    val doctype: String,
    val docname: String,
    val visitedBy: String,
    val visitedAt: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyM: Float,
    val note: String,
    val mapsLink: String
)

data class RouteLink(val url: String, val used: Int, val skipped: Int)

private const val MAX_STOPS = 9
private const val POOR_ACCURACY_M = 100f

/** Used when the phone gives no accuracy figure, so the sheet warns instead of claiming 0 m. */
const val UNKNOWN_ACCURACY_M = 9_999f

private fun coord(value: Double): String = String.format(Locale.US, "%.6f", value)

fun mapsLink(lat: Double, lon: Double): String =
    "https://www.google.com/maps/search/?api=1&query=${coord(lat)},${coord(lon)}"

fun visitPayload(doctype: String, docname: String, user: String, visitedAt: String, draft: VisitDraft): Map<String, Any?> =
    buildMap {
        put("reference_doctype", doctype)
        put("reference_docname", docname)
        put("visited_by", user)
        put("visited_at", visitedAt)
        put("latitude", draft.latitude)
        put("longitude", draft.longitude)
        put("accuracy", draft.accuracyM.toDouble())
        put("maps_link", mapsLink(draft.latitude, draft.longitude))
        if (draft.note.isNotBlank()) put("note", draft.note.trim())
    }

private fun number(value: Any?): Double? = when (value) {
    is Number -> value.toDouble()
    is String -> value.toDoubleOrNull()
    else -> null
}

fun visitFromRow(row: Map<String, Any?>): Visit? {
    val name = row["name"] as? String ?: return null
    val lat = number(row["latitude"]) ?: return null
    val lon = number(row["longitude"]) ?: return null
    return Visit(
        name = name,
        doctype = row["reference_doctype"] as? String ?: "",
        docname = row["reference_docname"] as? String ?: "",
        visitedBy = row["visited_by"] as? String ?: "",
        visitedAt = row["visited_at"] as? String ?: "",
        latitude = lat, longitude = lon,
        accuracyM = (number(row["accuracy"]) ?: 0.0).toFloat(),
        note = row["note"] as? String ?: "",
        mapsLink = row["maps_link"] as? String ?: mapsLink(lat, lon)
    )
}

/** Straight-line distance in metres (haversine). */
fun distanceMeters(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
    val r = 6_371_000.0
    val dLat = Math.toRadians(bLat - aLat)
    val dLon = Math.toRadians(bLon - aLon)
    val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(aLat)) * cos(Math.toRadians(bLat)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * r * atan2(sqrt(h), sqrt(1 - h))
}

/**
 * A Google Maps driving route through [stops]. With a starting point the nearest stops are used first, and the
 * farthest of them becomes the destination. Maps accepts 9 intermediate stops; extra stops are counted in `skipped`.
 */
fun routeUrl(stops: List<Visit>, fromLat: Double?, fromLon: Double?): RouteLink {
    if (stops.isEmpty()) return RouteLink("", 0, 0)
    val ordered = if (fromLat != null && fromLon != null) {
        stops.sortedBy { distanceMeters(fromLat, fromLon, it.latitude, it.longitude) }
    } else stops
    val used = ordered.take(MAX_STOPS)
    val destination = used.last()
    val waypoints = used.dropLast(1).joinToString("%7C") { "${coord(it.latitude)},${coord(it.longitude)}" }
    val url = buildString {
        append("https://www.google.com/maps/dir/?api=1&travelmode=driving")
        if (fromLat != null && fromLon != null) append("&origin=${coord(fromLat)},${coord(fromLon)}")
        append("&destination=${coord(destination.latitude)},${coord(destination.longitude)}")
        if (waypoints.isNotEmpty()) append("&waypoints=$waypoints")
    }
    return RouteLink(url, used.size, ordered.size - used.size)
}

/** Location providers to try, best first. Below Android 12 the GPS provider needs the precise-location permission. */
fun usableProviders(gpsEnabled: Boolean, networkEnabled: Boolean, hasFine: Boolean, sdk: Int): List<String> = buildList {
    if (gpsEnabled && (hasFine || sdk >= 31)) add("gps")
    if (networkEnabled) add("network")
}

fun accuracyWarning(accuracyM: Float): Boolean = accuracyM > POOR_ACCURACY_M
