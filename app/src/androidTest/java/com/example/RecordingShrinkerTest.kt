package com.example

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.recording.RecordingShrinker
import com.example.recording.recordingSeconds
import java.io.BufferedOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Needs a real phone: the audio encoder is part of Android. */
@RunWith(AndroidJUnit4::class)
class RecordingShrinkerTest {
    private val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir

    @Test fun aRecordingBecomesSmallAndKeepsItsLength() {
        val big = File(cache, "big.wav").also { writeTone(it, SECONDS) }
        val small = RecordingShrinker.shrink(big, cache)
        try {
            assertTrue("was ${small.length()} bytes", small.length() < SECONDS * 5_000L)
            assertEquals(SECONDS.toDouble(), recordingSeconds(small)!!.toDouble(), 2.0)
        } finally {
            big.delete(); small.delete()
        }
    }

    private fun writeTone(file: File, seconds: Int) {
        val samples = seconds * RATE
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(samples * 2)
        BufferedOutputStream(file.outputStream()).use { out ->
            out.write(header.array())
            repeat(samples) {
                val value = (sin(2 * PI * 440 * it / RATE) * 8_000).toInt()
                out.write(value and 0xFF); out.write((value shr 8) and 0xFF)
            }
        }
    }

    private companion object {
        const val RATE = 44_100
        const val SECONDS = 60
    }
}
