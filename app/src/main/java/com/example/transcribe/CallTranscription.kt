package com.example.transcribe

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.local.CallLogEntity
import com.example.data.local.SecureCredentialStore
import com.example.whisper.WhisperEngine
import com.example.worker.ModelDownloadWorker
import com.example.worker.TranscriptionWorker
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** What the settings screen shows about transcription. */
data class TranscriptionStatus(
    val supported: Boolean = false,
    val modelReady: Boolean = false,
    /** 0-100 while the model downloads, null when it is not downloading right now. */
    val downloadPercent: Int? = null,
    val downloadFailed: Boolean = false,
    val waiting: Int = 0,
    val notSent: Int = 0,
    val failed: Int = 0,
    val lastError: String? = null
)

/** Switches call transcription on and off and starts its background work. */
class CallTranscription(private val context: Context, private val settings: SecureCredentialStore) {
    val queue by lazy {
        TranscriptQueue(TranscriptDatabase.open(context).transcriptDao(), File(context.filesDir, "transcribe"))
    }
    val model = SpeechModel(File(context.filesDir, "speech-model"))

    val status: Flow<TranscriptionStatus>
        get() = combine(
            queue.all,
            WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(DOWNLOAD_WORK)
        ) { transcripts, downloads -> statusOf(transcripts, downloads.lastOrNull()) }

    suspend fun isOn(): Boolean = WhisperEngine.isSupported() && settings.getSettings().transcribeCalls

    suspend fun setOn(on: Boolean) {
        settings.setTranscribeCalls(on)
        if (on) {
            startWork()
        } else {
            val work = WorkManager.getInstance(context)
            work.cancelUniqueWork(TRANSCRIBE_WORK)
            work.cancelUniqueWork(DOWNLOAD_WORK)
            queue.clear()
        }
    }

    /** Called for each recorded call, before its upload starts, because the upload deletes the recording. */
    suspend fun onCallRecorded(call: CallLogEntity) {
        if (isOn() && queue.add(call)) startWork()
    }

    /** Transcribes what is waiting, first fetching the model if this phone does not have it. */
    fun startWork() {
        if (model.isReady()) enqueueTranscribing() else downloadModel(allowMobileData = false)
    }

    fun downloadModel(allowMobileData: Boolean) {
        val network = if (allowMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(network).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.SECONDS)
            .build()
        // Keep a download under way, unless the rep just allowed mobile data for it.
        val policy = if (allowMobileData) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(DOWNLOAD_WORK, policy, request)
    }

    private fun enqueueTranscribing() {
        val request = OneTimeWorkRequestBuilder<TranscriptionWorker>()
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(TRANSCRIBE_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    private fun statusOf(transcripts: List<CallTranscriptEntity>, download: WorkInfo?): TranscriptionStatus {
        fun count(status: TranscriptStatus) = transcripts.count { it.status == status.name }
        return TranscriptionStatus(
            supported = WhisperEngine.isSupported(),
            modelReady = model.isReady(),
            downloadPercent = download?.takeIf { it.state == WorkInfo.State.RUNNING }
                ?.progress?.getInt(ModelDownloadWorker.KEY_PERCENT, 0),
            downloadFailed = download?.state == WorkInfo.State.FAILED,
            waiting = count(TranscriptStatus.WAITING),
            notSent = count(TranscriptStatus.READY),
            failed = count(TranscriptStatus.FAILED),
            lastError = transcripts.lastOrNull { it.error != null }?.error
        )
    }

    private companion object {
        const val TRANSCRIBE_WORK = "onebook_transcribe"
        const val DOWNLOAD_WORK = "onebook_speech_model"
    }
}
