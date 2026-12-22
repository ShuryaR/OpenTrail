package com.example.ui.components

import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.reminders.ReminderRules
import java.util.Locale

/** The body of the follow-up reminders card in Settings. */
@Composable
fun ReminderSettings(rules: ReminderRules, onChange: (ReminderRules) -> Unit, onTest: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Ring when a follow-up call is due", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                "Rings for your open CRM call tasks, even when the app is closed. Other tasks show a notification. Follows your phone's silent switch.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = rules.enabled,
            onCheckedChange = { onChange(rules.copy(enabled = it)) },
            modifier = Modifier.testTag("reminders_switch")
        )
    }
    if (!rules.enabled) return

    TimeRow("Ring from", rules.startMinute) { onChange(rules.copy(startMinute = it)) }
    TimeRow("Ring until", rules.endMinute) { onChange(rules.copy(endMinute = it)) }
    TimeRow("Tasks with no time ring at", rules.dateOnlyMinute) { onChange(rules.copy(dateOnlyMinute = it)) }
    if (rules.endMinute <= rules.startMinute) {
        Text(
            "The end is not after the start, so follow-ups ring at any hour.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
    OutlinedButton(onClick = onTest, modifier = Modifier.testTag("reminder_test_button")) { Text("Test: ring in 10 seconds") }
}

@Composable
private fun TimeRow(label: String, minutes: Int, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = {
            TimePickerDialog(
                context, { _, hour, minute -> onPick(hour * 60 + minute) },
                minutes / 60, minutes % 60, DateFormat.is24HourFormat(context)
            ).show()
        }) { Text(clockLabel(minutes)) }
    }
}

/** 570 becomes "9:30 AM". */
internal fun clockLabel(minutes: Int): String {
    val hour = minutes / 60
    return String.format(Locale.US, "%d:%02d %s", if (hour % 12 == 0) 12 else hour % 12, minutes % 60, if (hour < 12) "AM" else "PM")
}
