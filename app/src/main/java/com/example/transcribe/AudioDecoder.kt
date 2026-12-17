package com.example.transcribe

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Decodes a recording in any format Android plays (m4a, amr, mp3, ogg...) to a [PcmFileAudio] file. */
object AudioDecoder {
    private const val TIMEOUT_US = 10_000L

    fun decode(recording: File, pcm: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(recording.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")
            } ?: error("No audio in the recording")
            extractor.selectTrack(track)
            decodeTrack(extractor, extractor.getTrackFormat(track), pcm)
        } finally {
            extractor.release()
        }
    }

    private fun decodeTrack(extractor: MediaExtractor, format: MediaFormat, pcm: File) {
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            drain(codec, extractor, format, pcm)
            codec.stop()
        } finally {
            codec.release()
        }
    }

    private fun drain(codec: MediaCodec, extractor: MediaExtractor, inputFormat: MediaFormat, pcm: File) {
        var format = inputFormat
        var writer: PcmFileWriter? = null
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        try {
            while (true) {
                if (!inputDone) inputDone = feed(codec, extractor)
                val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                // The decoder knows the real rate and channels only once it has started.
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) format = codec.outputFormat
                if (index < 0) continue
                val out = writer ?: PcmFileWriter(pcm, format.getInteger(MediaFormat.KEY_SAMPLE_RATE)).also { writer = it }
                writeMono(codec.getOutputBuffer(index)!!, format, out)
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally {
            writer?.close()
        }
    }

    /** True once the end of the recording has been handed to the decoder. */
    private fun feed(codec: MediaCodec, extractor: MediaExtractor): Boolean {
        val index = codec.dequeueInputBuffer(TIMEOUT_US)
        if (index < 0) return false
        val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
        if (size < 0) {
            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
        extractor.advance()
        return false
    }

    private fun writeMono(buffer: ByteBuffer, format: MediaFormat, out: PcmFileWriter) {
        val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val isFloat = format.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
            format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        val frameBytes = channels * if (isFloat) 4 else 2
        while (buffer.remaining() >= frameBytes) {
            var sum = 0f
            repeat(channels) { sum += if (isFloat) buffer.getFloat() else buffer.getShort() / 32768f }
            out.add(sum / channels)
        }
    }
}
