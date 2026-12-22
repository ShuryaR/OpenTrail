package com.example.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import com.example.OneBookApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Runs when a follow-up is due, when a button on its notification is tapped, and when alarms must be set again. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? OneBookApplication ?: return
        val tasks = intent.getStringArrayListExtra(ReminderNotifications.EXTRA_TASKS).orEmpty()
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handle(app, intent.action, tasks)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(app: OneBookApplication, action: String?, tasks: List<String>) {
        when (action) {
            ACTION_DUE -> ringOrWait(app)
            ACTION_TEST -> ReminderRingService.ring(app, listOf(TEST_REMINDER))
            ACTION_SILENCE -> ReminderRingService.stop(app)
            ACTION_SNOOZE -> {
                ReminderRingService.stop(app)
                app.reminders.snooze(tasks, Snooze.TEN_MINUTES)
            }
            ACTION_DONE -> {
                ReminderRingService.stop(app)
                app.reminders.handled(tasks)
                tasks.forEach { app.repository.completeTask(it) }
            }
            // Android forgets alarms on a restart or update, and a new clock or time zone moves them.
            else -> app.reminders.reschedule()
        }
    }

    private suspend fun ringOrWait(app: OneBookApplication) {
        val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (audio.mode != AudioManager.MODE_NORMAL) {
            app.reminders.postpone(CALL_CHECK_MS)
            return
        }
        val (calls, others) = app.reminders.takeDue().partition { it.isCall }
        if (others.isNotEmpty()) ReminderNotifications.showTasksDue(app, others)
        if (calls.isNotEmpty()) ReminderRingService.ring(app, calls)
    }

    companion object {
        const val ACTION_DUE = "com.example.reminders.DUE"
        const val ACTION_TEST = "com.example.reminders.TEST"
        const val ACTION_SILENCE = "com.example.reminders.SILENCE"
        const val ACTION_SNOOZE = "com.example.reminders.SNOOZE"
        const val ACTION_DONE = "com.example.reminders.DONE"
        private const val CALL_CHECK_MS = 2 * 60_000L
    }
}
