package com.example.service

import android.telephony.TelephonyManager

/** What a phone-state announcement means, given the one before it. */
enum class CallStep {
    RINGING,

    /** Another call rings during one under way. The call being recorded stays the same. */
    WAITING_CALL,
    TALKING,

    /** Android repeats itself, sometimes adding the number the second time. */
    STILL_TALKING,
    ENDED,
    NONE;

    companion object {
        fun of(previous: String?, state: String): CallStep {
            val talking = previous == TelephonyManager.EXTRA_STATE_OFFHOOK
            val ringing = previous == TelephonyManager.EXTRA_STATE_RINGING
            return when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> if (talking) WAITING_CALL else RINGING
                TelephonyManager.EXTRA_STATE_OFFHOOK -> if (talking) STILL_TALKING else TALKING
                TelephonyManager.EXTRA_STATE_IDLE -> if (talking || ringing) ENDED else NONE
                else -> NONE
            }
        }
    }
}
