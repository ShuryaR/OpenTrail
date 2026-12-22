package com.example.transcribe

import com.example.whisper.SpeechEngine
import com.example.whisper.SpeechRegion

/** One speaker's words. [speaker] is 0 or 1: the model marks where the voice changes, not who is talking. */
data class TranscriptLine(val startSeconds: Int, val speaker: Int, val text: String)

/** Where a transcription stands. Saved as it goes, so one cut short carries on instead of starting over. */
data class TranscriptProgress(
    val resumeAtSeconds: Float = 0f,
    val speaker: Int = 0,
    val lines: List<TranscriptLine> = emptyList()
)

/**
 * Transcribes a call in chunks of up to 25 s cut at pauses, the length the model was trained on.
 * Silence is skipped, and the model's window is shrunk to each chunk to save time.
 */
class CallTranscriber(private val engine: SpeechEngine) {

    /** [onProgress] runs after every chunk; throwing from it (a cancelled job) stops the work. */
    suspend fun transcribe(
        audio: CallAudio,
        from: TranscriptProgress = TranscriptProgress(),
        onProgress: suspend (TranscriptProgress) -> Unit = {}
    ): List<TranscriptLine> {
        var progress = from
        while (progress.resumeAtSeconds < audio.seconds) {
            val start = progress.resumeAtSeconds
            val window = audio.read(start, WINDOW_SECONDS)
            if (window.isEmpty()) break
            val isLast = start + WINDOW_SECONDS >= audio.seconds
            val chunks = groupIntoChunks(engine.speechRegions(window, MAX_CHUNK_SECONDS))
            // The window may end mid-sentence, so its last chunk is redone at the start of the next one.
            val complete = if (isLast || chunks.size < 2) chunks else chunks.dropLast(1)
            for (chunk in complete) {
                progress = progress.plus(decodeWithRetry(slice(window, chunk)), start + chunk.start, start + chunk.end)
                onProgress(progress)
            }
            val next = if (complete.size < chunks.size) start + chunks.last().start else start + WINDOW_SECONDS
            progress = progress.copy(resumeAtSeconds = next)
        }
        return progress.lines
    }

    private fun TranscriptProgress.plus(text: String, startSeconds: Float, endSeconds: Float): TranscriptProgress {
        var voice = speaker
        val added = mutableListOf<TranscriptLine>()
        // Chunks are decoded on their own, so the speaker carries over unless a change is marked.
        text.split(TURN).forEachIndexed { i, part ->
            if (i > 0) voice = 1 - voice
            if (part.isNotBlank()) added += TranscriptLine(startSeconds.toInt(), voice, part.trim())
        }
        return TranscriptProgress(endSeconds, voice, joinSameSpeaker(lines + added))
    }

    private fun joinSameSpeaker(lines: List<TranscriptLine>): List<TranscriptLine> =
        lines.fold(mutableListOf()) { out, line ->
            val last = out.lastOrNull()
            if (last != null && last.speaker == line.speaker && line.startSeconds - last.startSeconds < MAX_LINE_SECONDS) {
                out[out.lastIndex] = last.copy(text = "${last.text} ${line.text}")
            } else {
                out += line
            }
            out
        }

    /** Merges neighbouring stretches of speech into chunks up to [MAX_CHUNK_SECONDS] long. */
    private fun groupIntoChunks(regions: List<SpeechRegion>): List<SpeechRegion> {
        val chunks = mutableListOf<SpeechRegion>()
        for (region in regions) {
            val current = chunks.lastOrNull()
            if (current != null && region.end - current.start <= MAX_CHUNK_SECONDS) {
                chunks[chunks.lastIndex] = SpeechRegion(current.start, region.end)
            } else {
                chunks += region
            }
        }
        return chunks
    }

    private fun decodeWithRetry(chunk: FloatArray): String {
        val text = decode(chunk)
        if (!looksSparse(text, chunk.size)) return text
        // The model sometimes stops after a word or two; each half on its own recovers more.
        val middle = chunk.size / 2
        val retried = decode(chunk.copyOfRange(0, middle)) + " " + decode(chunk.copyOfRange(middle, chunk.size))
        return if (wordCount(retried) > wordCount(text)) retried else text
    }

    /** Repeats are collapsed within a turn; doing it across turns would erase the markers. */
    private fun decode(samples: FloatArray): String =
        engine.transcribe(samples, audioContextFor(samples.size))
            .split(TURN).joinToString(TURN) { RepeatCollapser.collapse(it) }

    private fun looksSparse(text: String, samples: Int): Boolean {
        val seconds = samples.toFloat() / SPEECH_SAMPLE_RATE
        return seconds >= MIN_RETRY_SECONDS && wordCount(text) / seconds < SPARSE_WORDS_PER_SECOND
    }

    private fun wordCount(text: String) = text.split(SPACES).count { it.isNotBlank() }

    private fun slice(window: FloatArray, region: SpeechRegion): FloatArray {
        val from = (region.start * SPEECH_SAMPLE_RATE).toInt().coerceIn(0, window.size)
        val to = (region.end * SPEECH_SAMPLE_RATE).toInt().coerceIn(from, window.size)
        return window.copyOfRange(from, to)
    }

    private fun audioContextFor(samples: Int): Int =
        (samples / SAMPLES_PER_POSITION + CONTEXT_MARGIN).coerceAtMost(FULL_CONTEXT)

    internal companion object {
        const val TURN = "\n"
        const val WINDOW_SECONDS = 300f
        const val MAX_CHUNK_SECONDS = 25f
        /** Long monologues still get a fresh time now and then. */
        const val MAX_LINE_SECONDS = 60
        const val MIN_RETRY_SECONDS = 3f
        const val SPARSE_WORDS_PER_SECOND = 0.8f
        // The model sees 50 positions per second of audio; 1500 is its full 30 s window.
        const val SAMPLES_PER_POSITION = SPEECH_SAMPLE_RATE / 50
        const val CONTEXT_MARGIN = 64
        const val FULL_CONTEXT = 1500
        val SPACES = Regex("\\s+")
    }
}
