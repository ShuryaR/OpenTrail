package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.visits.CheckInPhase
import com.example.visits.CheckInState
import com.example.visits.accuracyWarning
import java.util.Locale

/** Confirms the place before anything is saved: where, how accurate, and an optional note. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInSheet(
    state: CheckInState,
    onNote: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    if (state.phase == CheckInPhase.IDLE && state.message == null) return
    val saving = state.phase == CheckInPhase.SAVING
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(
        confirmValueChange = { !saving } // a save already on its way is not abandoned by a swipe
    )
    val context = androidx.compose.ui.platform.LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Check in here", style = MaterialTheme.typography.titleLarge)
            val draft = state.draft
            when {
                state.phase == CheckInPhase.LOCATING -> Text("Finding your location…", modifier = Modifier.testTag("checkin_locating"))
                draft != null -> {
                    Text(
                        String.format(Locale.US, "%.5f, %.5f", draft.latitude, draft.longitude),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    val acc = if (draft.accuracyM >= com.example.visits.UNKNOWN_ACCURACY_M) "Accuracy unknown"
                    else String.format(Locale.US, "Accurate to about %.0f m", draft.accuracyM)
                    Text(
                        if (accuracyWarning(draft.accuracyM)) "$acc. That is rough; move outside for a better fix, or save anyway." else acc,
                        color = if (accuracyWarning(draft.accuracyM)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = draft.note, onValueChange = onNote, label = { Text("Note (optional)") },
                        modifier = Modifier.fillMaxWidth().testTag("checkin_note")
                    )
                }
            }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("checkin_message")) }
            if (state.needsSettings) {
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    android.net.Uri.fromParts("package", context.packageName, null)
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("checkin_open_settings")
                ) { Text("Open settings") }
            }
            Button(
                onClick = onSave, enabled = state.canSave(),
                modifier = Modifier.fillMaxWidth().testTag("checkin_save")
            ) { Text(if (state.phase == CheckInPhase.SAVING) "Saving…" else "Save visit") }
            OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}
