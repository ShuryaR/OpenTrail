package com.example

import com.example.service.CallStep
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric, because the state names are not compile-time constants. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CallStepTest {
    /** The steps for a series of states, keeping the earlier call while another one waits, as the receiver does. */
    private fun steps(vararg states: String): List<CallStep> {
        var previous: String? = null
        return states.map { state ->
            CallStep.of(previous, state).also { if (it != CallStep.WAITING_CALL) previous = state }
        }
    }

    @Test fun outgoingAndIncomingCalls() {
        assertEquals(listOf(CallStep.TALKING, CallStep.ENDED), steps("OFFHOOK", "IDLE"))
        assertEquals(listOf(CallStep.RINGING, CallStep.TALKING, CallStep.ENDED), steps("RINGING", "OFFHOOK", "IDLE"))
        assertEquals(listOf(CallStep.RINGING, CallStep.ENDED), steps("RINGING", "IDLE"))
    }

    @Test fun aWaitingCallDoesNotReplaceTheOneUnderWay() {
        assertEquals(
            listOf(CallStep.TALKING, CallStep.WAITING_CALL, CallStep.STILL_TALKING, CallStep.ENDED),
            steps("OFFHOOK", "RINGING", "OFFHOOK", "IDLE")
        )
    }

    @Test fun repeatedIdleEndsNothingTwice() {
        assertEquals(listOf(CallStep.TALKING, CallStep.ENDED, CallStep.NONE), steps("OFFHOOK", "IDLE", "IDLE"))
    }
}
