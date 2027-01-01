package com.example.recording

import android.media.MediaMetadataRetriever
import java.io.File

/** Frappe refuses files over 25 MB unless the site raises its limit. The margin is for the rest of the form. */
const val MAX_UPLOAD_BYTES = 24_000_000L

/** Dialling and ringing are recorded too, so a recording may run this much longer than the talk time. */
private const val MAX_EXTRA_SECONDS = 180

/** False when the recording is far too long for the call: it holds something else, and must not go on this lead. */
fun recordingFitsCall(audioSeconds: Int, callSeconds: Int): Boolean = audioSeconds <= callSeconds + MAX_EXTRA_SECONDS

/** Length of a recording, or null when Android cannot read it. */
fun recordingSeconds(file: File): Int? {
    val reader = MediaMetadataRetriever()
    return try {
        reader.setDataSource(file.absolutePath)
        reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.let { (it / 1000).toInt() }
    } catch (e: RuntimeException) {
        null
    } finally {
        runCatching { reader.release() }
    }
}
