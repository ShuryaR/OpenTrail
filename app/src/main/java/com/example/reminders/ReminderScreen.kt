package com.example.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Who to call and why. Snooze applies to everything on the screen; Call and Done to one follow-up. */
@Composable
fun ReminderScreen(
    due: List<DueReminder>,
    onCall: (DueReminder) -> Unit,
    onDone: (DueReminder) -> Unit,
    onOpen: (DueReminder) -> Unit,
    onSnooze: (Snooze) -> Unit,
    onClose: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.safeDrawingPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = when {
                    due.any { !it.isCall } -> if (due.size > 1) "${due.size} tasks due" else "Task due"
                    due.size > 1 -> "${due.size} follow-ups to call"
                    else -> "Time to follow up"
                },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(due, key = { it.task }) { ReminderCard(it, onCall, onDone, onOpen) }
            }
            if (due.any { it.task.isNotBlank() }) SnoozeRow(onSnooze)
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterHorizontally).testTag("reminder_close")) { Text("Close") }
        }
    }
}

@Composable
private fun ReminderCard(
    reminder: DueReminder,
    onCall: (DueReminder) -> Unit,
    onDone: (DueReminder) -> Unit,
    onOpen: (DueReminder) -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(reminder.who, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (reminder.reason != reminder.who) Text(reminder.reason, style = MaterialTheme.typography.bodyLarge)
            if (reminder.detail.isNotBlank()) {
                Text(
                    reminder.detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 8,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (reminder.task.isNotBlank()) CardButtons(reminder, onCall, onDone, onOpen)
        }
    }
}

@Composable
private fun CardButtons(
    reminder: DueReminder,
    onCall: (DueReminder) -> Unit,
    onDone: (DueReminder) -> Unit,
    onOpen: (DueReminder) -> Unit
) {
    if (reminder.phone.isNotBlank()) {
        Button(onClick = { onCall(reminder) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("reminder_call")) {
            Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text("Call now")
        }
    } else if (reminder.isCall) {
        Text("No phone number on this record", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { onDone(reminder) }, modifier = Modifier.weight(1f).testTag("reminder_done")) { Text("Done") }
        if (reminder.docname.isNotBlank()) {
            OutlinedButton(onClick = { onOpen(reminder) }, modifier = Modifier.weight(1f).testTag("reminder_open")) { Text("Open record") }
        }
    }
}

@Composable
private fun SnoozeRow(onSnooze: (Snooze) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Snooze", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Snooze.entries.forEach { choice ->
                OutlinedButton(onClick = { onSnooze(choice) }, modifier = Modifier.weight(1f).testTag("snooze_${choice.name}")) {
                    Text(choice.label, maxLines = 1)
                }
            }
        }
    }
}
