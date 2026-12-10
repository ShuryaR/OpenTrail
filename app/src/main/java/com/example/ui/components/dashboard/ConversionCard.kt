package com.example.ui.components.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.example.dashboard.ConvRow
import com.example.dashboard.ratePercent

private const val SHOWN = 8

/** Leads created in the period and how many are Qualified now, by source or owner. Managers only (the caller decides). */
@Composable
fun ConversionCard(title: String, rows: List<ConvRow>, modifier: Modifier = Modifier) {
    if (rows.isEmpty()) return
    SectionCard(modifier.testTag("conversion_" + title.lowercase().replace(' ', '_'))) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        rows.take(SHOWN).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(row.key, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    "${row.leads} leads · ${row.qualified} qualified · ${ratePercent(row)}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (rows.size > SHOWN) {
            Text("+ ${rows.size - SHOWN} more", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
