package com.example.visits

/** The Visits screen: recent visits from the whole team and the ones picked for a route. */
data class VisitsState(
    val visits: List<Visit> = emptyList(),
    val selected: Set<String> = emptySet(),
    val loading: Boolean = false,
    val error: String? = null,
    val planning: Boolean = false,
    /** A finished route waiting for the screen to open it; cleared by [routeShown]. */
    val route: RouteLink? = null
) {
    fun toggle(name: String): VisitsState =
        copy(selected = if (name in selected) selected - name else selected + name)

    /** Picked visits in list order; two visits to the same lead or deal count as one stop. */
    fun selectedVisits(): List<Visit> = visits.filter { it.name in selected }.distinctBy { it.doctype to it.docname }

    fun canPlan(): Boolean = selected.isNotEmpty() && !planning

    fun beginPlanning() = copy(planning = true)

    fun routeReady(link: RouteLink) = copy(planning = false, route = link)

    fun routeShown() = copy(route = null)

    /** New list from the CRM; picks for visits that are no longer there are dropped. */
    fun reloaded(fresh: List<Visit>): VisitsState =
        copy(visits = fresh, selected = selected.intersect(fresh.map { it.name }.toSet()), loading = false, error = null)
}
