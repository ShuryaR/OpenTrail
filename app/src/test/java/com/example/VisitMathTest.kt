package com.example

import com.example.visits.Visit
import com.example.visits.VisitDraft
import com.example.visits.accuracyWarning
import com.example.visits.distanceMeters
import com.example.visits.mapsLink
import com.example.visits.routeUrl
import com.example.visits.visitFromRow
import com.example.visits.visitPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisitMathTest {
    private fun visit(name: String, lat: Double, lon: Double) =
        Visit(name, "CRM Lead", "L-$name", "a@x.in", "2026-12-08 10:00:00", lat, lon, 10f, "", mapsLink(lat, lon))

    @Test fun mapsLinkUsesSixDecimalsWithADot() {
        assertTrue(mapsLink(13.0827, 80.2707).endsWith("query=13.082700,80.270700"))
        assertTrue(mapsLink(13.0827, 80.2707).startsWith("https://www.google.com/maps/search/?api=1"))
    }

    @Test fun payloadCarriesEveryDoctypeField() {
        val p = visitPayload("CRM Lead", "L1", "a@x.in", "2026-12-08 10:00:00", VisitDraft(13.0827, 80.2707, 12.5f, "met owner"))
        assertEquals("CRM Lead", p["reference_doctype"]); assertEquals("L1", p["reference_docname"])
        assertEquals("a@x.in", p["visited_by"]); assertEquals("2026-12-08 10:00:00", p["visited_at"])
        assertEquals(13.0827, p["latitude"]); assertEquals(80.2707, p["longitude"])
        assertEquals(12.5, p["accuracy"]); assertEquals("met owner", p["note"])
        assertTrue((p["maps_link"] as String).contains("13.082700,80.270700"))
    }

    @Test fun blankNoteIsOmitted() {
        val p = visitPayload("CRM Lead", "L1", "a@x.in", "t", VisitDraft(1.0, 2.0, 5f, "  "))
        assertFalse(p.containsKey("note"))
    }

    @Test fun rowWithoutCoordinatesIsDropped() {
        assertNull(visitFromRow(mapOf("name" to "VISIT-1", "reference_docname" to "L1")))
        assertNotNull(visitFromRow(mapOf("name" to "VISIT-1", "reference_doctype" to "CRM Lead", "reference_docname" to "L1",
            "latitude" to 13.0, "longitude" to 80.0, "visited_by" to "a@x.in", "visited_at" to "2026-12-08 10:00:00")))
    }

    @Test fun distanceChennaiCentralToMarina() {
        val d = distanceMeters(13.0827, 80.2757, 13.0500, 80.2824)
        assertEquals(3_700.0, d, 3_700.0 * 0.08)
    }

    @Test fun routeStartsFromTheOriginNearestFirst() {
        val far = visit("far", 13.20, 80.30); val near = visit("near", 13.01, 80.21); val mid = visit("mid", 13.10, 80.25)
        val link = routeUrl(listOf(far, near, mid), 13.0, 80.2)
        assertEquals(3, link.used); assertEquals(0, link.skipped)
        assertTrue(link.url.contains("origin=13.000000,80.200000"))
        assertTrue(link.url.contains("destination=13.200000,80.300000")) // farthest is last
        assertTrue(link.url.contains("waypoints=13.010000,80.210000%7C13.100000,80.250000"))
    }

    @Test fun moreThanNineStopsAreCapped() {
        val stops = (1..12).map { visit("v$it", 13.0 + it * 0.01, 80.2) }
        val link = routeUrl(stops, 13.0, 80.2)
        assertEquals(9, link.used); assertEquals(3, link.skipped)
    }

    @Test fun noStopsGivesNoUrl() {
        assertEquals("", routeUrl(emptyList(), null, null).url)
    }

    @Test fun accuracyOver100MetresWarns() {
        assertTrue(accuracyWarning(150f)); assertFalse(accuracyWarning(30f))
    }

    @Test fun gpsNeedsFinePermissionBeforeAndroid12() {
        assertEquals(listOf("network"), com.example.visits.usableProviders(true, true, hasFine = false, sdk = 30))
        assertEquals(listOf("gps", "network"), com.example.visits.usableProviders(true, true, hasFine = true, sdk = 30))
        assertEquals(listOf("gps", "network"), com.example.visits.usableProviders(true, true, hasFine = false, sdk = 31))
        assertEquals(emptyList<String>(), com.example.visits.usableProviders(false, false, hasFine = true, sdk = 30))
    }

    @Test fun unknownAccuracyIsTreatedAsPoor() {
        assertTrue(accuracyWarning(com.example.visits.UNKNOWN_ACCURACY_M))
    }
}
