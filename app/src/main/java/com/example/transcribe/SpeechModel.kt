package com.example.transcribe

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Which model file to fetch. A new model gets a new file name, so phones with the old one download it. */
data class SpeechModelSpec(val fileName: String, val url: String, val sizeBytes: Long, val sha256: String)

/** Whisper small, fine-tuned on Tanglish phone calls (v4). */
val TANGLISH_MODEL = SpeechModelSpec(
    fileName = "ggml-small-tanglish-q8_0.bin",
    url = "https://huggingface.co/obprojects/whisper-small-tanglish/resolve/main/ggml-small-tanglish-q8_0.bin",
    sizeBytes = 264_464_624L,
    sha256 = "6adb299f9a45d4cbbbbbdd525dfd0d41382434ca084ab161ca34635a3bbaf82a"
)

/** The model on this phone: downloaded once, resumed if interrupted, and checked before use. */
class SpeechModel(private val dir: File, private val spec: SpeechModelSpec = TANGLISH_MODEL) {
    val file = File(dir, spec.fileName)
    private val partFile = File(dir, "${spec.fileName}.part")

    fun isReady(): Boolean = file.length() == spec.sizeBytes

    suspend fun download(onPercent: suspend (Int) -> Unit) = withContext(Dispatchers.IO) {
        if (isReady()) return@withContext
        dir.mkdirs()
        if (partFile.length() > spec.sizeBytes) partFile.delete()
        if (partFile.length() < spec.sizeBytes) fetch(onPercent)
        if (sha256(partFile) != spec.sha256) {
            partFile.delete()
            throw IOException("The downloaded speech model is damaged")
        }
        if (!partFile.renameTo(file)) throw IOException("Could not save the speech model")
        dir.listFiles()?.filter { it != file }?.forEach { it.delete() }
    }

    private suspend fun fetch(onPercent: suspend (Int) -> Unit) = withContext(Dispatchers.IO) {
        val connection = (URL(spec.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            if (partFile.length() > 0) setRequestProperty("Range", "bytes=${partFile.length()}-")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw IOException("Speech model download failed (HTTP $code)")
            }
            // A plain 200 means the server sent the whole file, not the missing part.
            val append = code == HttpURLConnection.HTTP_PARTIAL
            var done = if (append) partFile.length() else 0L
            var percent = -1
            FileOutputStream(partFile, append).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        val now = (done * 100 / spec.sizeBytes).toInt()
                        if (now != percent) {
                            percent = now
                            onPercent(now)
                        }
                    }
                }
            }
            if (done < spec.sizeBytes) throw IOException("Speech model download was cut short")
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(target: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        target.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val BUFFER_BYTES = 1 shl 16
    }
}
