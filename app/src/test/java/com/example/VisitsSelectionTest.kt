package com.example

import com.example.visits.Visit
import com.example.visits.VisitsState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VisitsSelectionTest {
    private fun v(name: String) = Visit(name, "CRM Lead", "L-$name", "a@x.in", "2026-12-08 10:00:00", 13.0, 80.0, 5f, "", "")
    private val three = VisitsState(visits = listOf(v("a"), v("b"), v("c")))

    @Test fun toggleAddsThenRemoves() {
        val on = three.toggle("b")
        assertEquals(setOf("b"), on.selected)
        assertTrue(on.toggle("b").selected.isEmpty())
    }

    @Test fun selectedVisitsKeepTheListOrder() {
        val s = three.toggle("c").toggle("a")
        assertEquals(listOf("a", "c"), s.selectedVisits().map { it.name })
    }

    @Test fun selectionSurvivesAReloadForVisitsStillThere() {
        val s = three.toggle("a").toggle("b").reloaded(listOf(v("b"), v("d")))
        assertEquals(setOf("b"), s.selected)
        assertEquals(listOf("b", "d"), s.visits.map { it.name })
    }

    @Test fun planningFlagBlocksASecondRoutePlan() {
        assertTrue(three.toggle("a").beginPlanning().planning)
        assertTrue(three.toggle("a").beginPlanning().canPlan().not())
        assertTrue(three.toggle("a").canPlan())
        assertTrue(three.toggle("a").beginPlanning().routeReady(com.example.visits.RouteLink("u", 1, 0)).route != null)
        assertTrue(three.toggle("a").beginPlanning().routeReady(com.example.visits.RouteLink("u", 1, 0)).planning.not())
    }

    @Test fun routeIsHandedToTheScreenOnce() {
        val s = three.toggle("a").beginPlanning().routeReady(com.example.visits.RouteLink("u", 1, 0))
        assertTrue(s.routeShown().route == null)
    }

    @Test fun duplicateStopsAtTheSameLeadAreMerged() {
        val a1 = v("a1").copy(docname = "L1"); val a2 = v("a2").copy(docname = "L1"); val b = v("b")
        val s = VisitsState(visits = listOf(a1, a2, b)).toggle("a1").toggle("a2").toggle("b")
        assertEquals(listOf("a1", "b"), s.selectedVisits().map { it.name })
    }
}
