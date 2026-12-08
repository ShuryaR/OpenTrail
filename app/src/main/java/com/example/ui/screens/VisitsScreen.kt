package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.viewmodel.VisitsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VisitsScreen(
    viewModel: VisitsViewModel,
    onBack: () -> Unit,
    onOpenRecord: (doctype: String, docname: String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var skippedNote by rememberSaveable { mutableStateOf<String?>(null) }

    // The route is opened here, in the current Activity, once the view model has it ready.
    LaunchedEffect(state.route) {
        val link = state.route ?: return@LaunchedEffect
        skippedNote = if (link.skipped > 0) "Using ${link.used} of ${link.used + link.skipped} stops, the nearest ones." else null
        if (link.url.isNotBlank()) {
            val opened = runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (!opened) skippedNote = "No maps app or browser could open the route."
        }
        viewModel.routeShown()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Visits") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Last 14 days, everyone. Tick the places to visit, then plan a route.", style = MaterialTheme.typography.bodyMedium)
            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("visits_error"))
                OutlinedButton(onClick = { viewModel.refresh() }) { Text("Retry") }
            }
            if (state.loading) Text("Loading…")
            if (!state.loading && state.error == null && state.visits.isEmpty()) {
                Text("No visits yet. Open a lead or deal and tap Check in here.", modifier = Modifier.testTag("visits_empty"))
            }
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(state.visits, key = { it.name }) { visit ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenRecord(visit.doctype, visit.docname) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = visit.name in state.selected, onCheckedChange = { viewModel.toggle(visit.name) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(visit.docname, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${visit.visitedBy.substringBefore('@')} · ${visit.visitedAt.take(16)}" +
                                    if (visit.note.isNotBlank()) " · ${visit.note}" else "",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            skippedNote?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Button(
                onClick = { viewModel.planRoute() },
                enabled = state.canPlan(),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("visits_plan_route")
            ) {
                Text(
                    when {
                        state.planning -> "Finding your position…"
                        state.selected.isEmpty() -> "Plan route"
                        else -> "Plan route (${state.selected.size})"
                    }
                )
            }
        }
    }
}
