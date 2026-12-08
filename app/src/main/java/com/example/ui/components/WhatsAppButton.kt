package com.example.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.SignalGreen
import com.example.util.openWhatsApp
import com.example.util.whatsAppDigits

/** A 48 dp button that opens a WhatsApp chat with [phone]. Disabled when the number cannot be messaged. */
@Composable
fun WhatsAppButton(phone: String, name: String, modifier: Modifier = Modifier, tag: String = "whatsapp_button") {
    val context = LocalContext.current
    val usable = whatsAppDigits(phone) != null
    IconButton(
        onClick = { openWhatsApp(context, phone) },
        enabled = usable,
        modifier = modifier.size(48.dp).testTag(tag)
    ) {
        Icon(Icons.Filled.Chat, contentDescription = "WhatsApp $name", tint = if (usable) SignalGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
    }
}
