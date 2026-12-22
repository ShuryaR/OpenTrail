package com.example.reminders

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** Rings for up to 30 seconds. It is a service so the ringing survives the app being closed. */
class ReminderRingService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var ringer: Ringer

    override fun onCreate() {
        super.onCreate()
        ringer = Ringer(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val due = ringingFor
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
        // Android kills an app that asks for a foreground service and does not show its notification.
        ServiceCompat.startForeground(this, ReminderNotifications.RINGING_ID, ReminderNotifications.ringing(this, due), type)
        if (due.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        ReminderNotifications.clearMissed(this)
        ringer.start()
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ nobodyAnswered(due) }, RING_MS)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = stopSelf()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ringer.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun nobodyAnswered(due: List<DueReminder>) {
        if (due.any { it.task.isNotBlank() }) ReminderNotifications.showMissed(this, due)
        stopSelf()
    }

    companion object {
        private const val RING_MS = 30_000L
        @Volatile private var ringingFor: List<DueReminder> = emptyList()

        fun ring(context: Context, due: List<DueReminder>) {
            ringingFor = due
            runCatching { ContextCompat.startForegroundService(context, Intent(context, ReminderRingService::class.java)) }
                .onFailure {
                    // Android can refuse when exact alarms are switched off. The rep still gets the notification.
                    Log.w("ReminderRingService", "Could not ring: ${it.message}")
                    ReminderNotifications.showMissed(context, due)
                }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ReminderRingService::class.java))
            ReminderNotifications.clearMissed(context)
        }
    }
}
