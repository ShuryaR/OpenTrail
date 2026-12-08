package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Shortest number WhatsApp can use: country code plus a subscriber number. */
private const val MIN_WHATSAPP_DIGITS = 8

/**
 * The number as WhatsApp wants it: digits only, with the country code and no `+` (`917904183832`).
 * Null for blanks, USSD/short codes and anything too short to be a phone number.
 */
fun whatsAppDigits(raw: String?): String? {
    if (raw.isNullOrBlank() || raw.any { it == '*' || it == '#' }) return null
    val digits = PhoneNormalizer.toDialable(raw).filter { it.isDigit() }
    return digits.takeIf { it.length >= MIN_WHATSAPP_DIGITS }
}

/** `https://wa.me/<digits>`, the link WhatsApp itself documents for starting a chat; null without a usable number. */
fun whatsAppUri(raw: String?): String? = whatsAppDigits(raw)?.let { "https://wa.me/$it" }

/**
 * Opens a chat with [raw] using whatever handles WhatsApp links: WhatsApp, WhatsApp Business, or both
 * (Android then asks which, and the user can pick a default). With neither installed the link opens in
 * the browser, which offers to install WhatsApp. Returns false when there was no usable number or
 * nothing could open the link.
 */
fun openWhatsApp(context: Context, raw: String?): Boolean {
    val uri = whatsAppUri(raw)?.let(Uri::parse) ?: return false
    val opened = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
    if (!opened) Toast.makeText(context, "WhatsApp is not installed on this phone", Toast.LENGTH_SHORT).show()
    return opened
}
