package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.transcribe.TranscriptionStatus

/** The body of the call transcription card in Settings. */
@Composable
fun CallTranscriptionSettings(
    enabled: Boolean,
    status: TranscriptionStatus,
    onEnabledChange: (Boolean) -> Unit,
    onUseMobileData: () -> Unit
) {
    if (!status.supported) {
        Hint("This phone cannot transcribe calls. It needs a 64-bit processor.")
        return
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Add call transcripts to the CRM", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Hint(
                "Recorded calls are turned into text on this phone and added as a note on the lead or deal, or on the call itself when there is neither. " +
                    "Needs one 265 MB download. Turning this off deletes transcripts that have not been sent."
            )
        }
        Switch(checked = enabled, onCheckedChange = onEnabledChange, modifier = Modifier.testTag("transcribe_calls_switch"))
    }
    if (!enabled) return

    if (!status.modelReady) ModelDownload(status, onUseMobileData)
    for (line in transcriptionSummary(status)) Hint(line)
    if (status.lastError != null) {
        Text(status.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun ModelDownload(status: TranscriptionStatus, onUseMobileData: () -> Unit) {
    val percent = status.downloadPercent
    if (percent != null) {
        Hint("Downloading the speech model: $percent%")
        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        return
    }
    Hint(if (status.downloadFailed) "The speech model could not be downloaded." else "The speech model downloads when this phone is on Wi-Fi.")
    OutlinedButton(onClick = onUseMobileData, modifier = Modifier.padding(top = 4.dp).testTag("download_speech_model_button")) {
        Text("Download now, on any network")
    }
}

/** What is still on the phone, in words; empty when there is nothing to say. */
internal fun transcriptionSummary(status: TranscriptionStatus): List<String> = buildList {
    if (status.waiting > 0) add("${calls(status.waiting)} waiting to be transcribed.")
    if (status.notSent > 0) {
        add("${calls(status.notSent)} transcribed but not sent yet. Each goes out once its call is in the CRM.")
    }
    if (status.failed > 0) add("${calls(status.failed)} could not be transcribed.")
}

private fun calls(count: Int) = if (count == 1) "1 call" else "$count calls"

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
