package com.example

import com.example.service.CardPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RingCardPolicyTest {
    @Test fun blankRingSkippedWhenCardAlreadyShownForThisCall() {
        // card shown at t=1000 (numbered broadcast), this call began at t=900, blank broadcast at t=1100
        assertTrue(CardPolicy.skipBlankRing(cardShownMs = 1000, callStartMs = 900, idleMs = 0, ringMs = 1100))
    }

    @Test fun blankRingNotSkippedWhenNoCardYetForThisCall() {
        assertFalse(CardPolicy.skipBlankRing(cardShownMs = 100, callStartMs = 900, idleMs = 0, ringMs = 1100))
    }

    @Test fun blankRingSkippedWhenCallAlreadyEnded() {
        assertTrue(CardPolicy.skipBlankRing(cardShownMs = 0, callStartMs = 900, idleMs = 1200, ringMs = 1100))
    }

    @Test fun knownCallerAlwaysGetsCard() {
        assertTrue(CardPolicy.allowed(known = true, excluded = true, crmOnly = true))
    }

    @Test fun unknownNumberGetsNoCardWhenExcludedOrCrmOnly() {
        assertFalse(CardPolicy.allowed(known = false, excluded = true, crmOnly = false))
        assertFalse(CardPolicy.allowed(known = false, excluded = false, crmOnly = true))
        assertTrue(CardPolicy.allowed(known = false, excluded = false, crmOnly = false))
    }
}
