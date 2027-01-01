package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dashboard.AgentStats
import com.example.dashboard.DashboardData
import com.example.dashboard.DashboardPeriod
import com.example.dashboard.LastDashboard
import com.example.dashboard.buildDashboardView
import com.example.data.repository.CrmRepository
import com.example.data.repository.RepoResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val period: DashboardPeriod = DashboardPeriod.TODAY,
    val showTeam: Boolean = false,
    val isManager: Boolean = false,
    val loading: Boolean = true,
    val error: String? = null,
    val lastUpdatedMs: Long? = null,
    val me: AgentStats? = null,
    val team: List<AgentStats> = emptyList(),
    val bySource: List<com.example.dashboard.ConvRow> = emptyList(),
    val byAgent: List<com.example.dashboard.ConvRow> = emptyList(),
    val selectedAgent: String? = null,
    val dailyGoal: Int = 50
)

/** Two months of data covers the current month and the previous one, the widest comparison. */
private const val HISTORY_MS = 62L * 24 * 60 * 60 * 1000

class DashboardViewModel(private val repository: CrmRepository) : ViewModel() {

    private val _state = MutableStateFlow(DashboardUiState())
    val state: StateFlow<DashboardUiState> = _state.asStateFlow()

    private var data: DashboardData? = null
    private var me: String = ""

    init {
        refresh()
    }

    fun selectPeriod(period: DashboardPeriod) {
        _state.update { it.copy(period = period) }
        recompute()
    }

    fun setShowTeam(team: Boolean) {
        _state.update { it.copy(showTeam = team && it.isManager, selectedAgent = null) }
    }

    /** Opens one agent's numbers from the team table; null goes back to the table. */
    fun selectAgent(agent: String?) {
        _state.update { it.copy(selectedAgent = agent) }
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val session = repository.credentialStore.getAuthSession()
            me = session.loggedInUser.trim()
            showLast()
            val goal = repository.credentialStore.settingsFlow.first().dailyCallGoal
            val manager = repository.fetchIsManager()
            val since = System.currentTimeMillis() - HISTORY_MS
            var warning: String? = null
            var result = repository.fetchDashboardData(since, teamWide = manager)
            if (manager && result is RepoResult.Error) {
                // The team fetch failed: still show the manager's own numbers, with a visible message.
                warning = "Team numbers could not be loaded. Showing your own."
                result = repository.fetchDashboardData(since, teamWide = false)
            }
            when (result) {
                is RepoResult.Success -> {
                    data = result.data
                    repository.lastDashboard = LastDashboard(me, manager, result.data)
                    _state.update {
                        it.copy(
                            isManager = manager,
                            showTeam = it.showTeam && manager && warning == null,
                            dailyGoal = goal,
                            loading = false,
                            error = warning ?: if (result.data.partial) "Some data could not be loaded, so numbers may be low." else null,
                            lastUpdatedMs = result.data.loadedAtMs
                        )
                    }
                    recompute()
                }
                is RepoResult.Error -> _state.update {
                    it.copy(
                        // A failed load cannot tell who is a manager, so keep what the last good one said.
                        isManager = manager || (data != null && it.isManager),
                        dailyGoal = goal,
                        loading = false,
                        error = if (data == null) result.message else "${result.message} Showing the last numbers loaded."
                    )
                }
            }
        }
    }

    /** Fills an empty screen with this user's last numbers while new ones load. */
    private fun showLast() {
        val last = repository.lastDashboard?.takeIf { data == null && it.user == me } ?: return
        data = last.data
        _state.update { it.copy(isManager = last.isManager, lastUpdatedMs = last.data.loadedAtMs) }
        recompute()
    }

    private fun recompute() {
        val loaded = data ?: return
        val view = buildDashboardView(loaded, _state.value.period, me, System.currentTimeMillis())
        _state.update { it.copy(me = view.me, team = view.team, bySource = view.bySource, byAgent = view.byAgent) }
    }

    class Factory(private val repository: CrmRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = DashboardViewModel(repository) as T
    }
}
