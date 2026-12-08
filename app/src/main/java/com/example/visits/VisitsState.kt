package com.example.visits

/** The Visits screen: recent visits from the whole team and the ones picked for a route. */
data class VisitsState(
    val visits: List<Visit> = emptyList(),
    val selected: Set<String> = emptySet(),
    val loading: Boolean = false,
    val error: String? = null
) {
    fun toggle(name: String): VisitsState =
        copy(selected = if (name in selected) selected - name else selected + name)

    fun selectedVisits(): List<Visit> = visits.filter { it.name in selected }

    /** New list from the CRM; picks for visits that are no longer there are dropped. */
    fun reloaded(fresh: List<Visit>): VisitsState =
        copy(visits = fresh, selected = selected.intersect(fresh.map { it.name }.toSet()), loading = false, error = null)
}
