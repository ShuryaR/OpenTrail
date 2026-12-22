package com.example.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.MainActivity

/** The one Android alarm behind the reminders, plus a separate one for the test in Settings. */
class ReminderAlarm(private val context: Context) {
    private val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun set(atMs: Long) = schedule(atMs, intent(ReminderReceiver.ACTION_DUE))

    fun cancel() = manager.cancel(intent(ReminderReceiver.ACTION_DUE))

    fun setTest(atMs: Long) = schedule(atMs, intent(ReminderReceiver.ACTION_TEST))

    private fun schedule(atMs: Long, action: PendingIntent) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        // The kind the clock app uses. Vivo held the ordinary exact alarm back 23 seconds with the screen off.
        if (exact) manager.setAlarmClock(AlarmManager.AlarmClockInfo(atMs, openApp()), action)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, action)
    }

    /** Opened when the rep taps the next alarm in the phone's status panel. */
    private fun openApp() = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun intent(action: String) = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
