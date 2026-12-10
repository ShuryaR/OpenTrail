package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dashboard.DashboardPeriod
import com.example.dashboard.goalTarget
import com.example.ui.components.SkeletonList
import com.example.ui.components.dashboard.FunnelCard
import com.example.ui.components.dashboard.GoalRing
import com.example.ui.components.dashboard.OutcomesBar
import com.example.ui.components.dashboard.PeriodChips
import com.example.ui.components.dashboard.TalkTimeCard
import com.example.ui.components.dashboard.TeamTable
import com.example.ui.components.dashboard.agentDisplayName
import com.example.ui.viewmodel.DashboardViewModel
import com.example.util.RelativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(viewModel: DashboardViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // What the page is about: one agent's numbers, or the whole team's table.
    val teamTable = state.showTeam && state.selectedAgent == null
    val subject = if (state.showTeam) state.team.firstOrNull { it.agent == state.selectedAgent } else null
    val shown = subject ?: state.me

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (subject != null) agentDisplayName(subject.agent) else "Dashboard") },
                navigationIcon = {
                    IconButton(onClick = { if (subject != null) viewModel.selectAgent(null) else onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = if (subject != null) "Back to team" else "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }, enabled = !state.loading, modifier = Modifier.testTag("dashboard_refresh")) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh dashboard")
                    }
                }
            )
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.loading && state.me != null,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.padding(padding).fillMaxSize()
        ) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize().testTag("dashboard_list")
            ) {
                if (state.isManager) item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !state.showTeam, onClick = { viewModel.setShowTeam(false) }, label = { Text("Me") },
                            modifier = Modifier.padding(vertical = 4.dp).testTag("dashboard_me_chip"))
                        FilterChip(selected = state.showTeam, onClick = { viewModel.setShowTeam(true) }, label = { Text("Team") },
                            modifier = Modifier.padding(vertical = 4.dp).testTag("dashboard_team_chip"))
                    }
                }
                item { PeriodChips(selected = state.period, onSelect = viewModel::selectPeriod) }

                state.error?.let { message ->
                    item {
                        Row(Modifier.fillMaxWidth().testTag("dashboard_error"), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { viewModel.refresh() }) { Text("Retry") }
                        }
                    }
                }

                if (state.loading && state.me == null) {
                    item { SkeletonList(rows = 4) }
                } else if (teamTable) {
                    item { TeamTable(team = state.team, me = state.me?.agent.orEmpty(), onSelect = viewModel::selectAgent) }
                } else if (shown != null) {
                    val now = System.currentTimeMillis()
                    val target = goalTarget(state.period, state.dailyGoal, now)
                    val caption = when (state.period) {
                        DashboardPeriod.TODAY -> "Goal ${state.dailyGoal} a day"
                        else -> "Target so far: ${state.dailyGoal} a day × days elapsed"
                    }
                    item { GoalRing(done = shown.current.conversations, target = target, caption = caption) }
                    item { FunnelCard(shown) }
                    item { OutcomesBar(shown.current) }
                    item { TalkTimeCard(shown) }
                    if (state.isManager && state.showTeam) {
                        item { com.example.ui.components.dashboard.ConversionCard("Leads by source", state.bySource) }
                        item { com.example.ui.components.dashboard.ConversionCard("Leads by owner", state.byAgent) }
                    }
                }

                state.lastUpdatedMs?.let { updated ->
                    item {
                        Text(
                            "Updated ${RelativeTime.format(System.currentTimeMillis(), updated)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("dashboard_updated")
                        )
                    }
                }
            }
        }
    }
}
