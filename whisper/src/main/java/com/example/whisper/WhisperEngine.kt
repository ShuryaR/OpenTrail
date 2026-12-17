package com.example.whisper

import android.content.Context
import android.os.Build
import java.io.Closeable
import java.io.File

/** A stretch of speech, in seconds from the start of the audio. */
data class SpeechRegion(val start: Float, val end: Float)

/** Turns 16 kHz mono audio into text. An interface so the chunking rules can be tested without the model. */
interface SpeechEngine {
    fun speechRegions(samples: FloatArray, maxSpeechSeconds: Float): List<SpeechRegion>

    /** Text of one short chunk, with '\n' wherever the speaker changes. [audioContext] 0 = the full 30 s window. */
    fun transcribe(samples: FloatArray, audioContext: Int): String
}

/**
 * The speech model and the silence detector, loaded together. Holds roughly the model's size in memory, so
 * close it when done. Use from one thread at a time.
 */
class WhisperEngine private constructor(private var model: Long, private var vad: Long) : SpeechEngine, Closeable {
    private val threads = fastCoreCount()

    override fun speechRegions(samples: FloatArray, maxSpeechSeconds: Float): List<SpeechRegion> {
        check(vad != 0L) { "Engine is closed" }
        val flat = checkNotNull(WhisperNative.speechRegions(vad, samples, maxSpeechSeconds)) { "Speech detection failed" }
        return (flat.indices step 2).map { SpeechRegion(flat[it], flat[it + 1]) }
    }

    override fun transcribe(samples: FloatArray, audioContext: Int): String {
        check(model != 0L) { "Engine is closed" }
        val text = checkNotNull(WhisperNative.transcribe(model, threads, samples, audioContext)) { "Transcription failed" }
        return String(text, Charsets.UTF_8).trim(' ')
    }

    override fun close() {
        if (model != 0L) WhisperNative.closeModel(model)
        if (vad != 0L) WhisperNative.closeVad(vad)
        model = 0L
        vad = 0L
    }

    companion object {
        private const val VAD_ASSET = "ggml-silero-v5.1.2.bin"

        fun isSupported(): Boolean = "arm64-v8a" in Build.SUPPORTED_ABIS

        fun open(context: Context, modelFile: File): WhisperEngine {
            val vadFile = copyAssetOnce(context, VAD_ASSET)
            val model = WhisperNative.openModel(modelFile.absolutePath)
            check(model != 0L) { "Could not load the speech model" }
            val vad = WhisperNative.openVad(vadFile.absolutePath, fastCoreCount())
            if (vad == 0L) {
                WhisperNative.closeModel(model)
                error("Could not load the silence detector")
            }
            return WhisperEngine(model, vad)
        }

        /** whisper.cpp opens models by path, so the bundled one is copied out of the APK. */
        private fun copyAssetOnce(context: Context, name: String): File {
            val file = File(context.filesDir, name)
            if (file.exists()) return file
            val part = File(context.filesDir, "$name.part")
            context.assets.open(name).use { input -> part.outputStream().use(input::copyTo) }
            check(part.renameTo(file)) { "Could not unpack $name" }
            return file
        }

        /** Slow cores hold the fast ones back, so only cores quicker than the slowest are used. */
        private fun fastCoreCount(): Int {
            val speeds = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { cpu ->
                runCatching {
                    File("/sys/devices/system/cpu/cpu$cpu/cpufreq/cpuinfo_max_freq").readText().trim().toInt()
                }.getOrNull()
            }
            val slowest = speeds.minOrNull() ?: return 4
            return speeds.count { it > slowest }.coerceAtLeast(2)
        }
    }
}

internal object WhisperNative {
    init {
        System.loadLibrary("whisper")
    }

    external fun openModel(path: String): Long
    external fun closeModel(ptr: Long)
    external fun transcribe(ptr: Long, threads: Int, audio: FloatArray, audioContext: Int): ByteArray?
    external fun openVad(path: String, threads: Int): Long
    external fun closeVad(ptr: Long)
    external fun speechRegions(ptr: Long, audio: FloatArray, maxSpeechSeconds: Float): FloatArray?
}
