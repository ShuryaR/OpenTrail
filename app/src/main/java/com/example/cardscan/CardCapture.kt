package com.example.cardscan

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/** A new empty JPEG in the app's private cache for the camera app to fill. */
fun newCardPhotoFile(context: Context): File {
    val dir = File(context.cacheDir, "cards").apply { mkdirs() }
    return File(dir, "card-${System.currentTimeMillis()}.jpg")
}

fun cardPhotoUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

/** All the text on a card photo, read on the phone. Empty when nothing could be read. */
suspend fun readCardText(context: Context, file: File): String {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    return try {
        val image = InputImage.fromFilePath(context, Uri.fromFile(file))
        suspendCancellableCoroutine { cont ->
            recognizer.process(image)
                .addOnSuccessListener { cont.resume(it.text) }
                .addOnFailureListener { cont.resume("") }
        }
    } catch (e: Exception) {
        ""
    } finally {
        recognizer.close()
    }
}

/** Deletes card photos older than a day; they are personal data and only needed until the lead is saved. */
fun sweepOldCardPhotos(context: Context, maxAgeMs: Long = 24L * 60 * 60 * 1000) {
    val dir = File(context.cacheDir, "cards")
    val files = dir.listFiles()?.toList().orEmpty()
    staleCardFiles(files, System.currentTimeMillis(), maxAgeMs).forEach { it.delete() }
}

/** Newest non-empty camera result not already in [known]; used when the screen was recreated and lost the file path. */
fun latestCardPhoto(context: Context, known: List<File>): File? =
    File(context.cacheDir, "cards").listFiles()
        ?.filter { it.length() > 0L && known.none { k -> k.absolutePath == it.absolutePath } }
        ?.maxByOrNull { it.lastModified() }
