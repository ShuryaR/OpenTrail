package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.repository.CrmRepository
import com.example.data.repository.RepoResult
import com.example.visits.FixResult
import com.example.visits.RouteLink
import com.example.visits.VisitsState
import com.example.visits.currentFix
import com.example.visits.hasLocationPermission
import com.example.visits.routeUrl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class VisitsViewModel(private val repository: CrmRepository, private val appContext: Context) : ViewModel() {
    private val _state = MutableStateFlow(VisitsState(loading = true))
    val state: StateFlow<VisitsState> = _state

    init { refresh() }

    fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val res = repository.recentVisits()) {
                is RepoResult.Success -> _state.update { it.reloaded(res.data) }
                is RepoResult.Error -> _state.update { it.copy(loading = false, error = res.message) }
            }
        }
    }

    fun toggle(name: String) = _state.update { it.toggle(name) }

    /** The Maps route for the picked visits, starting from where the agent is now when permission allows. */
    fun planRoute(onReady: (RouteLink) -> Unit) {
        val picked = _state.value.selectedVisits()
        if (picked.isEmpty()) return
        viewModelScope.launch {
            val fix = if (hasLocationPermission(appContext)) (currentFix(appContext, 8_000) as? FixResult.Ok)?.draft else null
            onReady(routeUrl(picked, fix?.latitude, fix?.longitude))
        }
    }

    class Factory(private val repository: CrmRepository, private val appContext: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = VisitsViewModel(repository, appContext.applicationContext) as T
    }
}
