package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.OneBookApplication
import com.example.transcribe.AudioDecoder
import com.example.transcribe.CallTranscriber
import com.example.transcribe.PcmFileAudio
import com.example.transcribe.TranscriptLine
import com.example.transcribe.TranscriptProgress
import com.example.transcribe.countFromAnswer
import com.example.whisper.WhisperEngine
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Transcribes waiting calls on the phone, then hands them to the sync worker to post. Works offline. */
class TranscriptionWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? OneBookApplication ?: return Result.failure()
        val transcription = app.transcription
        if (!transcription.isOn() || !transcription.model.isReady() || !transcription.queue.hasWaiting()) return Result.success()

        showAsForeground("Transcribing calls", NOTIFICATION_ID)
        withContext(Dispatchers.Default) {
            WhisperEngine.open(applicationContext, transcription.model.file).use { engine ->
                val transcriber = CallTranscriber(engine)
                transcription.queue.transcribeWaiting { recording, call, from, onProgress ->
                    transcribe(transcriber, recording, call.durationSeconds, from) {
                        ensureActive()
                        onProgress(it)
                    }
                }
            }
        }
        app.repository.enqueueSyncWorker()
        return Result.success()
    }

    private suspend fun transcribe(
        transcriber: CallTranscriber,
        recording: File,
        talkSeconds: Int,
        from: TranscriptProgress,
        onProgress: suspend (TranscriptProgress) -> Unit
    ): List<TranscriptLine> {
        val pcm = File(applicationContext.cacheDir, "transcribe.pcm")
        try {
            AudioDecoder.decode(recording, pcm)
            return PcmFileAudio(pcm).use { audio ->
                countFromAnswer(transcriber.transcribe(audio, from, onProgress), audio.seconds, talkSeconds)
            }
        } finally {
            pcm.delete()
        }
    }

    private companion object {
        const val NOTIFICATION_ID = 4101
    }
}
