package com.example.reminders

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.OneBookApplication
import com.example.R

/** Stands in for a real follow-up when the rep tests the ringing from Settings. */
val TEST_REMINDER = DueReminder(task = "", who = "Test reminder", reason = "Follow-ups will ring like this")

object ReminderNotifications {
    const val EXTRA_TASKS = "reminder_tasks"
    const val EXTRA_CALL = "reminder_call"
    // Different numbers, or Android would give one notification another one's tasks.
    private const val OPEN = 0
    private const val CALL = 1
    private const val OPEN_TASKS = 2
    const val RINGING_ID = 7001
    private const val MISSED_ID = 7002
    private const val TASKS_ID = 7003

    /** Opens the full screen on a locked phone, and drops down with buttons on one in use. */
    fun ringing(context: Context, due: List<DueReminder>): Notification {
        val tasks = tasksOf(due)
        val open = screen(context, tasks, OPEN)
        val builder = base(context, OneBookApplication.CHANNEL_REMINDER, due)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setDeleteIntent(broadcast(context, ReminderReceiver.ACTION_SILENCE, tasks))
        val only = due.singleOrNull()
        if (only != null && only.phone.isNotBlank()) builder.addAction(0, "Call now", screen(context, tasks, CALL))
        if (tasks.isNotEmpty()) builder.addAction(0, "Snooze 10 min", broadcast(context, ReminderReceiver.ACTION_SNOOZE, tasks))
        if (only != null && tasks.isNotEmpty()) builder.addAction(0, "Done", broadcast(context, ReminderReceiver.ACTION_DONE, tasks))
        return builder.build()
    }

    /** What stays behind, silently, after nobody answered. */
    fun showMissed(context: Context, due: List<DueReminder>) =
        show(context, MISSED_ID, base(context, OneBookApplication.CHANNEL_REMINDER_MISSED, due), screen(context, tasksOf(due), OPEN))

    /** Tasks that are not calls: an ordinary notification, no ringing. */
    fun showTasksDue(context: Context, due: List<DueReminder>) {
        val note = base(context, OneBookApplication.CHANNEL_TASK_DUE, due)
            .setContentTitle(if (due.size == 1) "Task due" else "${due.size} tasks due")
            .setContentText(due.joinToString(", ") { it.reason })
            .setStyle(NotificationCompat.BigTextStyle().bigText(due.joinToString("\n") { it.reason }))
        show(context, TASKS_ID, note, screen(context, tasksOf(due), OPEN_TASKS))
    }

    @SuppressLint("MissingPermission")
    private fun show(context: Context, id: Int, note: NotificationCompat.Builder, open: PendingIntent) {
        runCatching { NotificationManagerCompat.from(context).notify(id, note.setContentIntent(open).setAutoCancel(true).build()) }
    }

    fun clearMissed(context: Context) = NotificationManagerCompat.from(context).cancel(MISSED_ID)

    private fun base(context: Context, channel: String, due: List<DueReminder>): NotificationCompat.Builder {
        val only = due.singleOrNull()
        val title = if (only != null) "Follow up: ${only.who}" else "${due.size} follow-ups to call"
        val text = if (only != null) only.detail.ifBlank { only.reason } else due.joinToString(", ") { it.who }
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
    }

    private fun tasksOf(due: List<DueReminder>) = ArrayList(due.map { it.task }.filter { it.isNotBlank() })

    /** Calling goes through the screen because Android does not let a notification button's receiver start a call. */
    private fun screen(context: Context, tasks: ArrayList<String>, purpose: Int): PendingIntent = PendingIntent.getActivity(
        context, purpose,
        Intent(context, ReminderActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putStringArrayListExtra(EXTRA_TASKS, tasks)
            .putExtra(EXTRA_CALL, purpose == CALL),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun broadcast(context: Context, action: String, tasks: ArrayList<String>): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ReminderReceiver::class.java).setAction(action).putStringArrayListExtra(EXTRA_TASKS, tasks),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
