package com.example.transcribe

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What the speech model listens to: 16 kHz mono. */
const val SPEECH_SAMPLE_RATE = 16_000

/** A decoded call, read a few minutes at a time: a whole hour as floats is more memory than an app gets. */
interface CallAudio {
    val seconds: Float

    fun read(fromSeconds: Float, lengthSeconds: Float): FloatArray
}

/** 16 kHz mono 16-bit samples in a temporary file. */
class PcmFileAudio(file: File) : CallAudio, Closeable {
    private val input = RandomAccessFile(file, "r")
    private val totalSamples = input.length() / BYTES_PER_SAMPLE

    override val seconds: Float = totalSamples.toFloat() / SPEECH_SAMPLE_RATE

    override fun read(fromSeconds: Float, lengthSeconds: Float): FloatArray {
        val from = (fromSeconds.toDouble() * SPEECH_SAMPLE_RATE).toLong().coerceIn(0, totalSamples)
        val count = (lengthSeconds.toDouble() * SPEECH_SAMPLE_RATE).toLong().coerceAtMost(totalSamples - from).toInt()
        val bytes = ByteArray(count * BYTES_PER_SAMPLE)
        input.seek(from * BYTES_PER_SAMPLE)
        input.readFully(bytes)
        val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(count) { shorts.get(it) / 32768f }
    }

    override fun close() = input.close()

    private companion object {
        const val BYTES_PER_SAMPLE = 2
    }
}

/** Takes mono samples at any rate, one at a time, and writes a [PcmFileAudio] file. */
class PcmFileWriter(file: File, fromRate: Int) : Closeable {
    private val out = BufferedOutputStream(file.outputStream(), 1 shl 16)
    private val resampler = LinearResampler(fromRate, SPEECH_SAMPLE_RATE) { writeSample(it) }

    fun add(sample: Float) = resampler.add(sample)

    private fun writeSample(sample: Float) {
        val value = (sample * 32767f).toInt().coerceIn(-32768, 32767)
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }

    override fun close() = out.close()
}

/** Linear interpolation, sample by sample. Good enough for speech. */
class LinearResampler(fromRate: Int, toRate: Int, private val sink: (Float) -> Unit) {
    private val step = fromRate.toDouble() / toRate
    private var inputIndex = -1L
    private var previous = 0f
    private var outputIndex = 0L

    fun add(sample: Float) {
        inputIndex++
        // Every output that falls between the previous sample and this one can be written now.
        while (outputIndex * step <= inputIndex) {
            val fraction = (outputIndex * step - (inputIndex - 1)).toFloat()
            sink(previous * (1 - fraction) + sample * fraction)
            outputIndex++
        }
        previous = sample
    }
}
