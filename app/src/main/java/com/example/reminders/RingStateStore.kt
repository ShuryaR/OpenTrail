package com.example.reminders

import android.content.Context

/** Remembers on the phone which follow-ups have rung or been snoozed, so a restart does not ring them again. */
class RingStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("follow_up_reminders", Context.MODE_PRIVATE)

    fun all(): Map<String, RingState> =
        prefs.all.mapNotNull { (task, value) -> decode(value as? String)?.let { task to it } }.toMap()

    fun put(states: Map<String, RingState>) {
        prefs.edit().apply { states.forEach { (task, state) -> putString(task, encode(state)) } }.commit()
    }

    /** Drops tasks that are gone from the CRM. */
    fun keepOnly(tasks: Set<String>) {
        val gone = prefs.all.keys - tasks
        if (gone.isNotEmpty()) prefs.edit().apply { gone.forEach { remove(it) } }.apply()
    }

    private fun encode(s: RingState) = "${s.rings}\t${s.lastRungMs}\t${s.snoozedUntilMs}\t${s.due}"

    private fun decode(text: String?): RingState? {
        val parts = text?.split('\t', limit = 4)?.takeIf { it.size == 4 } ?: return null
        return RingState(
            due = parts[3],
            rings = parts[0].toIntOrNull() ?: return null,
            lastRungMs = parts[1].toLongOrNull() ?: return null,
            snoozedUntilMs = parts[2].toLongOrNull() ?: return null
        )
    }
}
