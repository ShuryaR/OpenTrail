package com.example.recording

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.transcribe.AudioDecoder
import com.example.transcribe.SPEECH_SAMPLE_RATE
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream

/** Rewrites a long recording as small speech-quality audio: about 11 MB an hour, so two hours fit one upload. */
object RecordingShrinker {
    private const val BIT_RATE = 24_000
    private const val TIMEOUT_US = 10_000L
    private const val BYTES_PER_SECOND = SPEECH_SAMPLE_RATE * 2L

    fun shrink(recording: File, tempDir: File): File {
        val pcm = File(tempDir, "shrink_${recording.name}.pcm")
        val small = File(recording.parentFile, "${recording.nameWithoutExtension}_small.m4a")
        try {
            AudioDecoder.decode(recording, pcm)
            BufferedInputStream(pcm.inputStream(), 1 shl 16).use { encode(it, small) }
            return small
        } catch (e: Exception) {
            small.delete()
            throw e
        } finally {
            pcm.delete()
        }
    }

    private fun encode(pcm: InputStream, out: File) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SPEECH_SAMPLE_RATE, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            drain(codec, muxer, pcm)
            codec.stop()
            muxer.stop()
        } finally {
            codec.release()
            runCatching { muxer.release() }
        }
    }

    private fun drain(codec: MediaCodec, muxer: MediaMuxer, pcm: InputStream) {
        val info = MediaCodec.BufferInfo()
        val feeder = Feeder(codec, pcm)
        var track = -1
        while (true) {
            // Hand over all it can take before waiting for output: waiting after every small piece took most of the time.
            while (feeder.feed()) Unit
            var index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            while (index != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                if (index >= 0) {
                    // The codec's setup bytes are already in the track's format.
                    val isSetup = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (info.size > 0 && !isSetup) muxer.writeSampleData(track, codec.getOutputBuffer(index)!!, info)
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                index = codec.dequeueOutputBuffer(info, 0)
            }
        }
    }

    private class Feeder(private val codec: MediaCodec, private val pcm: InputStream) {
        private var sentBytes = 0L
        private var done = false

        /** False when the codec has no room now, or everything has been handed over. */
        fun feed(): Boolean {
            if (done) return false
            val index = codec.dequeueInputBuffer(0)
            if (index < 0) return false
            val buffer = codec.getInputBuffer(index)!!
            val chunk = ByteArray(buffer.remaining() and 1.inv())
            val size = readFully(pcm, chunk)
            buffer.put(chunk, 0, size)
            done = size == 0
            val flags = if (done) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
            codec.queueInputBuffer(index, 0, size, sentBytes * 1_000_000 / BYTES_PER_SECOND, flags)
            sentBytes += size
            return !done
        }
    }

    private fun readFully(input: InputStream, into: ByteArray): Int {
        var total = 0
        while (total < into.size) {
            val n = input.read(into, total, into.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }
}
