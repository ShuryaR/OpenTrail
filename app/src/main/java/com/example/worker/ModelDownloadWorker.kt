package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.OneBookApplication
import java.io.IOException

/** Fetches the speech model once, resuming where it stopped, then starts on the waiting calls. */
class ModelDownloadWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val transcription = (applicationContext as? OneBookApplication)?.transcription ?: return Result.failure()
        showAsForeground("Downloading the speech model", NOTIFICATION_ID)
        return try {
            transcription.model.download { percent -> setProgress(workDataOf(KEY_PERCENT to percent)) }
            transcription.startWork()
            Result.success()
        } catch (e: IOException) {
            android.util.Log.w("ModelDownloadWorker", "download stopped: ${e.message}")
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_PERCENT = "percent"
        private const val MAX_RETRIES = 10
        private const val NOTIFICATION_ID = 4102
    }
}
