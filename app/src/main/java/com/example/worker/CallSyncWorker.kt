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
        // Some phones freeze an app working with nothing on screen, and Android stops plain jobs after 10 minutes.
        if (app.repository.hasRecordingToShrink()) showAsForeground("Sending a long call recording", NOTIFICATION_ID)
        val callsSent = app.repository.syncPendingQueueOnce()
        // Set the alarm here too: Android may stop the app as soon as this returns.
        if (app.repository.refreshInBackground()) app.reminders.reschedule()
        val transcriptsSent = app.repository.postTranscripts()
        // Each retry waits twice as long, up to 5 hours, and everything else waits with it. One call the CRM keeps
        // refusing must not do that, so after a few tries leave it to the next 15-minute run.
        val giveUp = runAttemptCount >= MAX_RETRIES
        return if ((callsSent && transcriptsSent) || giveUp) Result.success() else Result.retry()
    }

    private companion object {
        const val MAX_RETRIES = 3
        const val NOTIFICATION_ID = 4103
    }
}
