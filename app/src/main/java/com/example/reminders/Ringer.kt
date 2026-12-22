package com.example.reminders

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings

/** The phone's own ringtone and vibration. Follows the phone's silent and vibrate switch, like a call does. */
class Ringer(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private var player: MediaPlayer? = null

    /** A real call takes the sound away; the reminder gives way to it. */
    private val focus = AudioManager.OnAudioFocusChangeListener { if (it < 0) stop() }

    fun start() {
        stop()
        when (audio.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> {
                play()
                vibrate()
            }
            AudioManager.RINGER_MODE_VIBRATE -> vibrate()
        }
    }

    fun stop() {
        player?.let { runCatching { it.release() } }
        player = null
        vibrator?.cancel()
        @Suppress("DEPRECATION")
        audio.abandonAudioFocus(focus)
    }

    private fun play() {
        @Suppress("DEPRECATION")
        audio.requestAudioFocus(focus, AudioManager.STREAM_RING, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        // A ringtone the app may not read, or none at all, must not lose the reminder.
        player = open(Settings.System.DEFAULT_RINGTONE_URI) ?: open(Settings.System.DEFAULT_ALARM_ALERT_URI)
        player?.start()
    }

    private fun open(sound: android.net.Uri): MediaPlayer? {
        val candidate = MediaPlayer()
        return runCatching {
            candidate.setAudioAttributes(attributes)
            candidate.setDataSource(context, sound)
            candidate.isLooping = true
            candidate.prepare()
            candidate
        }.onFailure { candidate.release() }.getOrNull()
    }

    private fun vibrate() {
        val pattern = longArrayOf(0, 800, 800)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0), attributes)
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0, attributes)
        }
    }
}
