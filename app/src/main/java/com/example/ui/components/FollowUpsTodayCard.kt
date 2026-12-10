package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.tasks.DueToday

private const val SHOWN = 3

/** The day's follow-up calls at the top of Recents: who to ring next, with one tap, and a way to the full task list. */
@Composable
fun FollowUpsTodayCard(
    due: DueToday,
    onCall: (String) -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier,
    staleLeads: Int = 0,
    onOpenStale: () -> Unit = {}
) {
    if (due.calls.isEmpty() && due.other.isEmpty() && staleLeads == 0) return
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("follow_ups_today_card")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Follow-ups today", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        buildString {
                            append("${due.calls.size} to call")
                            if (due.other.isNotEmpty()) append(" · ${due.other.size} other")
                            if (due.overdue > 0) append(" · ${due.overdue} overdue")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (due.overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onOpenTasks, modifier = Modifier.testTag("follow_ups_see_all")) { Text("See all") }
            }
            due.calls.take(SHOWN).forEach { task ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = task.contactName.ifBlank { task.title },
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (task.phone.isNotBlank()) {
                        IconButton(onClick = { onCall(task.phone) }) {
                            Icon(Icons.Filled.Phone, contentDescription = "Call ${task.contactName.ifBlank { task.title }}")
                        }
                    }
                }
            }
            if (staleLeads > 0) {
                TextButton(onClick = onOpenStale, modifier = Modifier.testTag("stale_leads_link")) {
                    Text(if (staleLeads == 1) "1 lead untouched for 30+ days" else "$staleLeads leads untouched for 30+ days")
                }
            }
            if (due.calls.size > SHOWN) {
                Text("+ ${due.calls.size - SHOWN} more calls", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
