package com.example

import com.example.transcribe.CallAudio
import com.example.transcribe.CallTranscriber
import com.example.transcribe.LinearResampler
import com.example.transcribe.PcmFileAudio
import com.example.transcribe.PcmFileWriter
import com.example.transcribe.RepeatCollapser
import com.example.transcribe.SPEECH_SAMPLE_RATE
import com.example.transcribe.TranscriptProgress
import com.example.whisper.SpeechEngine
import com.example.whisper.SpeechRegion
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CallTranscriberTest {
    /** A call where every sample holds its own second, so a chunk's first sample says where it came from. */
    private class FakeCall(override val seconds: Float) : CallAudio {
        override fun read(fromSeconds: Float, lengthSeconds: Float): FloatArray {
            val from = (fromSeconds * SPEECH_SAMPLE_RATE).toInt()
            val count = minOf(lengthSeconds, seconds - fromSeconds).times(SPEECH_SAMPLE_RATE).toInt()
            return FloatArray(count) { ((from + it) / SPEECH_SAMPLE_RATE).toFloat() }
        }
    }

    /** People talk from each [talkEvery] seconds for [talkFor]; a chunk's words name the seconds it holds. */
    private class FakeEngine(val talkEvery: Int, val talkFor: Int, val words: (first: Int, seconds: Int) -> String) : SpeechEngine {
        var contexts = mutableListOf<Int>()

        override fun speechRegions(samples: FloatArray, maxSpeechSeconds: Float): List<SpeechRegion> {
            val start = samples.first().toInt()
            val end = start + samples.size / SPEECH_SAMPLE_RATE
            return (start until end).filter { it % talkEvery == 0 }
                .map { SpeechRegion((it - start).toFloat(), minOf(it + talkFor, end).minus(start).toFloat()) }
        }

        override fun transcribe(samples: FloatArray, audioContext: Int): String {
            contexts += audioContext
            return words(samples.first().toInt(), samples.size / SPEECH_SAMPLE_RATE)
        }
    }

    private fun manyWords(first: Int, seconds: Int) = (first until first + seconds).joinToString(" ") { "s$it" }

    @Test fun everySecondOfALongCallIsTranscribedExactlyOnce() = runBlocking<Unit> {
        // 20 minutes of talk with no silence at all: windows must neither skip nor repeat anything.
        val engine = FakeEngine(talkEvery = 10, talkFor = 10, words = ::manyWords)
        val lines = CallTranscriber(engine).transcribe(FakeCall(1200f))
        assertEquals((0 until 1200).map { "s$it" }, lines.flatMap { it.text.split(" ") })
    }

    @Test fun stoppedWorkCarriesOnWhereItLeftOff() = runBlocking<Unit> {
        val whole = CallTranscriber(FakeEngine(10, 10, ::manyWords)).transcribe(FakeCall(700f))
        var saved = TranscriptProgress()
        runCatching {
            CallTranscriber(FakeEngine(10, 10, ::manyWords)).transcribe(FakeCall(700f)) {
                saved = it
                if (it.resumeAtSeconds > 400f) error("phone restarted")
            }
        }
        val resumed = CallTranscriber(FakeEngine(10, 10, ::manyWords)).transcribe(FakeCall(700f), saved)
        assertEquals(whole, resumed)
    }

    @Test fun silenceGivesNoLines() = runBlocking<Unit> {
        val silent = FakeEngine(talkEvery = 100_000, talkFor = 1) { _, _ -> "never asked" }
        assertTrue(CallTranscriber(silent).transcribe(FakeCall(400f), TranscriptProgress(resumeAtSeconds = 1f)).isEmpty())
    }

    @Test fun speakerChangesCarryAcrossChunks() = runBlocking<Unit> {
        val engine = FakeEngine(talkEvery = 100, talkFor = 20) { first, _ ->
            if (first == 0) "hello sir how are you today I am calling\nyes tell me what is it about please"
            else "so the price for twenty pieces is what exactly can you say\nit is four hundred rupees each plus tax"
        }
        val lines = CallTranscriber(engine).transcribe(FakeCall(200f))
        // B finished the first chunk, so B starts the second one.
        assertEquals(listOf(0, 1, 1, 0), lines.map { it.speaker })
        assertEquals(listOf(0, 0, 100, 100), lines.map { it.startSeconds })
    }

    @Test fun nearEmptyOutputIsRetriedInHalves() = runBlocking<Unit> {
        val engine = FakeEngine(talkEvery = 100, talkFor = 20) { first, seconds -> if (seconds >= 20) "Okay." else manyWords(first, seconds) }
        assertEquals(manyWords(0, 20), CallTranscriber(engine).transcribe(FakeCall(50f)).single().text)
    }

    @Test fun modelWindowFitsTheChunk() = runBlocking<Unit> {
        val engine = FakeEngine(talkEvery = 100, talkFor = 20, words = ::manyWords)
        CallTranscriber(engine).transcribe(FakeCall(50f))
        assertEquals(listOf(20 * 50 + 64), engine.contexts)
    }

    @Test fun repeatsAreCollapsed() {
        assertEquals("Okay.", RepeatCollapser.collapse("Okay. Okay. okay"))
        assertEquals("I'll pay. Bye", RepeatCollapser.collapse("I'll pay. I'll pay. Bye"))
    }

    @Test fun resamplingKeepsLengthAndValues() {
        val out = mutableListOf<Float>()
        val resampler = LinearResampler(44_100, 16_000) { out += it }
        repeat(44_100) { resampler.add(it.toFloat()) }
        assertEquals(16_000, out.size)
        // A straight ramp stays the same ramp.
        out.forEachIndexed { i, v -> assertTrue("at $i: $v", abs(v - i * 44_100.0 / 16_000) < 0.02) }
    }

    @Test fun lowRateRecordingsAreRaised() {
        val out = mutableListOf<Float>()
        val resampler = LinearResampler(8_000, 16_000) { out += it }
        listOf(0f, 2f, 4f).forEach(resampler::add)
        assertEquals(listOf(0f, 1f, 2f, 3f, 4f), out)
    }

    @Test fun pcmFileGivesBackAnyStretch() {
        val file = File.createTempFile("call", ".pcm")
        PcmFileWriter(file, SPEECH_SAMPLE_RATE).use { w -> repeat(2 * SPEECH_SAMPLE_RATE) { w.add(if (it < SPEECH_SAMPLE_RATE) -1f else 0.5f) } }
        PcmFileAudio(file).use { audio ->
            assertEquals(2f, audio.seconds)
            assertEquals(-1f, audio.read(0.5f, 0.1f).first(), 0.001f)
            assertEquals(0.5f, audio.read(1.5f, 10f).last(), 0.001f)
            assertEquals(SPEECH_SAMPLE_RATE / 2, audio.read(1.5f, 10f).size)
            assertEquals(0, audio.read(5f, 1f).size)
        }
        file.delete()
    }

}
