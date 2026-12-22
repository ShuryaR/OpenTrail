package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.OneBookApplication

class CallSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? OneBookApplication ?: return Result.failure()
        val callsSent = app.repository.syncPendingQueueOnce()
        val transcriptsSent = app.repository.postTranscripts()
        // Set the alarm here too: Android may stop the app as soon as this returns.
        if (app.repository.refreshTasks()) app.reminders.reschedule()
        return if (callsSent && transcriptsSent) Result.success() else Result.retry()
    }
}
