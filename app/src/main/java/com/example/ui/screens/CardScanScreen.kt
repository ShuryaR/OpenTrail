package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.cardscan.CardField
import com.example.cardscan.ScanMode
import com.example.cardscan.cardPhotoUri
import com.example.cardscan.latestCardPhoto
import com.example.cardscan.newCardPhotoFile
import com.example.ui.viewmodel.CardScanViewModel
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardScanScreen(
    viewModel: CardScanViewModel,
    onBack: () -> Unit,
    onOpenRecord: (doctype: String, docname: String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Saveable: turning the phone sideways (cards are landscape) recreates the activity while the camera is open.
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var started by rememberSaveable { mutableStateOf(false) }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val remembered = pendingPath?.let { File(it) }
        pendingPath = null
        val file = remembered?.takeIf { it.length() > 0L } ?: if (ok) latestCardPhoto(context, state.photos) else null
        if (ok && file != null && file.length() > 0L) viewModel.onPhoto(file)
        else {
            remembered?.delete() // cancelled: nothing is kept
            if (state.photos.isEmpty()) onBack()
        }
    }
    fun takePhoto() {
        val file = newCardPhotoFile(context)
        pendingPath = file.absolutePath
        runCatching { camera.launch(cardPhotoUri(context, file)) }.onFailure {
            pendingPath = null
            file.delete()
            if (state.photos.isEmpty()) onBack()
        }
    }
    LaunchedEffect(Unit) {
        if (!started) { started = true; takePhoto() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Scan card") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                state.photos.forEach { file ->
                    val bmp = remember(file) {
                        thumbnailOf(file)
                    }
                    if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = "Card photo", modifier = Modifier.height(72.dp))
                }
                OutlinedButton(onClick = { takePhoto() }, enabled = !state.busy, modifier = Modifier.testTag("scan_add_side")) {
                    Text(if (state.photos.isEmpty()) "Take photo" else "Add other side")
                }
            }

            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("scan_message")) }
            if (state.busy) Text("Working…")

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.mode == ScanMode.CREATE, onClick = { viewModel.setMode(ScanMode.CREATE) }, label = { Text("New lead") })
                FilterChip(
                    selected = state.mode == ScanMode.ATTACH, onClick = { viewModel.setMode(ScanMode.ATTACH) },
                    label = { Text(if (state.matches.isNotEmpty()) "Add to existing (${state.matches.size})" else "Add to existing") }
                )
            }

            if (state.mode == ScanMode.CREATE) {
                if (state.matches.isNotEmpty()) {
                    Text("This may already be in your CRM: ${state.matches.first().displayName}. Choose Add to existing to avoid a duplicate.")
                }
                val c = state.card
                Field("First name", c.firstName) { viewModel.edit(CardField.FIRST_NAME, it) }
                Field("Last name", c.lastName) { viewModel.edit(CardField.LAST_NAME, it) }
                Field("Company", c.company) { viewModel.edit(CardField.COMPANY, it) }
                Field("Job title", c.jobTitle) { viewModel.edit(CardField.JOB_TITLE, it) }
                Field("Phone numbers (comma separated)", c.phones.joinToString(", ")) { viewModel.edit(CardField.PHONES, it) }
                Field("Email", c.email) { viewModel.edit(CardField.EMAIL, it) }
                Field("Website", c.website) { viewModel.edit(CardField.WEBSITE, it) }
            } else {
                var query by remember { mutableStateOf("") }
                OutlinedTextField(
                    value = query, onValueChange = { query = it; viewModel.search(it) },
                    label = { Text("Search leads by name") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                state.matches.forEach { m ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.select(m.name) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = state.selected == m.name, onClick = { viewModel.select(m.name) })
                        Column {
                            Text(m.displayName, style = MaterialTheme.typography.bodyLarge)
                            Text(listOf(m.company, m.status).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Button(
                onClick = { viewModel.save { doctype, name -> onOpenRecord(doctype, name) } },
                enabled = state.canSave() || (state.savedLead != null && !state.busy),
                modifier = Modifier.fillMaxWidth().testTag("scan_save")
            ) {
                Text(
                    when {
                        state.savedLead != null -> "Retry attaching photo"
                        state.mode == ScanMode.CREATE -> "Create lead"
                        else -> "Attach card"
                    }
                )
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
        }
    }
}

/** A small preview turned upright using the photo's orientation tag, which cameras write instead of rotating pixels. */
private fun thumbnailOf(file: File): android.graphics.Bitmap? {
    val bmp = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 8 }) ?: return null
    val degrees = runCatching {
        when (android.media.ExifInterface(file.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }.getOrDefault(0f)
    if (degrees == 0f) return bmp
    val m = android.graphics.Matrix().apply { postRotate(degrees) }
    return android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth())
}
