package com.example.reminders

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.MainActivity
import com.example.OneBookApplication
import com.example.ui.theme.OneBookDialerTheme
import com.example.util.SimManager
import kotlinx.coroutines.launch

/** The full screen shown while a follow-up rings, over the lock screen if need be. */
class ReminderActivity : ComponentActivity() {
    private val app get() = application as OneBookApplication
    private var due by mutableStateOf<List<DueReminder>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        setContent {
            OneBookDialerTheme {
                ReminderScreen(due = due, onCall = ::call, onDone = ::done, onOpen = ::open, onSnooze = ::snooze, onClose = ::close)
            }
        }
        // After a rotation the call was already placed.
        show(intent, mayCall = savedInstanceState == null)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        show(intent, mayCall = true)
    }

    private fun show(intent: Intent, mayCall: Boolean) {
        val tasks = intent.getStringArrayListExtra(ReminderNotifications.EXTRA_TASKS).orEmpty()
        lifecycleScope.launch {
            due = if (tasks.isEmpty()) listOf(TEST_REMINDER) else app.reminders.load(tasks)
            if (due.isEmpty()) return@launch close()
            if (mayCall && intent.getBooleanExtra(ReminderNotifications.EXTRA_CALL, false)) call(due.first())
        }
    }

    private fun call(reminder: DueReminder) {
        ReminderRingService.stop(this)
        unlocked {
            lifecycleScope.launch {
                val sim = app.credentialStore.getSettings().workSimPreference
                if (!SimManager.placeNativeSimCall(this@ReminderActivity, reminder.phone, sim)) {
                    Toast.makeText(this@ReminderActivity, "Could not start the call", Toast.LENGTH_LONG).show()
                    return@launch
                }
                app.reminders.handled(listOf(reminder.task))
                remove(reminder)
            }
        }
    }

    private fun done(reminder: DueReminder) {
        ReminderRingService.stop(this)
        // Outlives this screen, which closes straight away.
        app.scope.launch {
            app.reminders.handled(listOf(reminder.task))
            app.repository.completeTask(reminder.task)
        }
        remove(reminder)
    }

    private fun open(reminder: DueReminder) {
        ReminderRingService.stop(this)
        unlocked {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(OneBookApplication.EXTRA_OPEN_DOCTYPE, reminder.doctype)
                    .putExtra(OneBookApplication.EXTRA_OPEN_DOCNAME, reminder.docname)
            )
            finish()
        }
    }

    private fun snooze(choice: Snooze) {
        val tasks = due.map { it.task }
        app.scope.launch { app.reminders.snooze(tasks, choice) }
        close()
    }

    private fun remove(reminder: DueReminder) {
        due = due - reminder
        if (due.isEmpty()) finish()
    }

    private fun close() {
        ReminderRingService.stop(this)
        finish()
    }

    /** Calls and customer records need the phone unlocked first. */
    private fun unlocked(action: () -> Unit) {
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !keyguard.isKeyguardLocked) return action()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = action()
        })
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
    }
}
