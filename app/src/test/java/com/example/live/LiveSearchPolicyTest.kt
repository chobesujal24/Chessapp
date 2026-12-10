package com.example.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSearchPolicyTest {
    @Test fun finalOnlySuppressesIntermediateUpdatesWithoutReducingMultiPv() {
        assertTrue(shouldPublishLiveEngineUpdate(false, false))
        assertTrue(shouldPublishLiveEngineUpdate(false, true))
        assertFalse(shouldPublishLiveEngineUpdate(true, false))
        assertTrue(shouldPublishLiveEngineUpdate(true, true))
    }

    @Test fun pauseCombinesIndependentReasons() {
        assertFalse(shouldPauseLive(false, true, false))
        assertTrue(shouldPauseLive(true, true, false))
        assertTrue(shouldPauseLive(false, false, false))
        assertTrue(shouldPauseLive(false, true, true))
        assertTrue(shouldPauseLive(true, true, true))
    }

    @Test fun ownTurnPolicyAllowsExplicitOpponentFeatures() {
        assertTrue(shouldSearchLiveTurn(false, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, true, false, false))
        assertFalse(shouldSearchLiveTurn(true, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, false, true, false))
        assertTrue(shouldSearchLiveTurn(true, false, false, true))
    }
}
