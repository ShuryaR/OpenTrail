package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.local.AppDatabase
import com.example.data.local.SecureCredentialStore
import com.example.data.repository.CrmRepository
import com.example.reminders.FollowUpReminders
import com.example.service.AudioPlaybackManager
import com.example.transcribe.CallTranscription
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class OneBookApplication : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var credentialStore: SecureCredentialStore
        private set

    lateinit var transcription: CallTranscription
        private set

    lateinit var repository: CrmRepository
        private set

    lateinit var reminders: FollowUpReminders
        private set

    /** For work that must finish even if the screen that started it closes. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var audioPlaybackManager: AudioPlaybackManager
        private set

    private val _pendingWrapUpCallId = MutableStateFlow<Long?>(null)
    val pendingWrapUpCallId: StateFlow<Long?> = _pendingWrapUpCallId.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        credentialStore = SecureCredentialStore(this)
        transcription = CallTranscription(this, credentialStore)
        repository = CrmRepository(this, database, credentialStore, transcription)
        audioPlaybackManager = AudioPlaybackManager(this, credentialStore)
        reminders = FollowUpReminders(
            context = this,
            database = database,
            signedIn = credentialStore.authSessionFlow.map { it.isAuthenticated },
            rules = credentialStore.settingsFlow.map { it.reminders }
        )
        createNotificationChannels()
        reminders.start(scope)
        // Background upload must never stop the app from starting.
        runCatching {
            repository.schedulePeriodicSync()
            repository.enqueueSyncWorker() // upload anything left over from the last run
        }
    }

    private val _pendingOpenRecord = MutableStateFlow<Pair<String, String>?>(null)
    /** A record (doctype, docname) the incoming-call card asked to open. */
    val pendingOpenRecord: StateFlow<Pair<String, String>?> = _pendingOpenRecord.asStateFlow()

    fun openRecordFromCard(doctype: String, docname: String) {
        _pendingOpenRecord.value = doctype to docname
    }

    fun clearPendingOpenRecord() {
        _pendingOpenRecord.value = null
    }

    fun triggerPostCallWrapUp(callLogId: Long) {
        _pendingWrapUpCallId.value = callLogId
    }

    fun clearPendingWrapUp() {
        _pendingWrapUpCallId.value = null
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return

        val recorderChannel = NotificationChannel(
            CHANNEL_RECORDER,
            getString(R.string.channel_recorder_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_recorder_desc)
            setShowBadge(false)
        }

        val postCallChannel = NotificationChannel(
            CHANNEL_POST_CALL,
            getString(R.string.channel_post_call_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_post_call_desc)
        }

        val syncChannel = NotificationChannel(
            CHANNEL_SYNC,
            getString(R.string.channel_sync_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_sync_desc)
        }

        // Silent: the ringing service plays the sound, so it can stop when the rep answers.
        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDER,
            getString(R.string.channel_reminder_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_reminder_desc)
            setSound(null, null)
            enableVibration(false)
        }

        val missedChannel = NotificationChannel(
            CHANNEL_REMINDER_MISSED,
            getString(R.string.channel_reminder_missed_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_reminder_missed_desc)
        }

        val taskDueChannel = NotificationChannel(
            CHANNEL_TASK_DUE,
            getString(R.string.channel_task_due_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.channel_task_due_desc)
        }

        manager.createNotificationChannels(listOf(recorderChannel, postCallChannel, syncChannel, reminderChannel, missedChannel, taskDueChannel))
    }

    companion object {
        const val CHANNEL_RECORDER = "onebook_recorder_channel"
        const val CHANNEL_POST_CALL = "onebook_post_call_channel"
        const val CHANNEL_SYNC = "onebook_sync_channel"
        const val CHANNEL_REMINDER = "onebook_reminder_channel"
        const val CHANNEL_TASK_DUE = "onebook_task_due_channel"
        const val CHANNEL_REMINDER_MISSED = "onebook_reminder_missed_channel"
        const val EXTRA_WRAP_UP_CALL_ID = "extra_wrap_up_call_id"
        const val EXTRA_OPEN_DOCTYPE = "extra_open_doctype"
        const val EXTRA_OPEN_DOCNAME = "extra_open_docname"
    }
}
