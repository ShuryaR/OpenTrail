package com.example.worker

import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import com.example.OneBookApplication
import com.example.R
import kotlinx.coroutines.CancellationException

/**
 * Lets long work run past Android's 10 minute limit, under a silent notification. Android may refuse while the
 * app is in the background; the work then still runs, and if it is cut off it resumes on the next run.
 */
internal suspend fun CoroutineWorker.showAsForeground(title: String, notificationId: Int) {
    val notification = NotificationCompat.Builder(applicationContext, OneBookApplication.CHANNEL_SYNC)
        .setSmallIcon(R.drawable.ic_launcher_foreground)
        .setContentTitle(title)
        .setOngoing(true)
        .setSilent(true)
        .build()
    try {
        setForeground(ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("ForegroundWork", "running without a foreground service: ${e.message}")
    }
}
