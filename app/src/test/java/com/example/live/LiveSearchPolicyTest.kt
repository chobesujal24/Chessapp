package com.example.live

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSearchPolicyTest {
    @Test fun ownTurnPolicyAllowsExplicitOpponentFeatures() {
        assertTrue(shouldSearchLiveTurn(false, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, true, false, false))
        assertFalse(shouldSearchLiveTurn(true, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, false, true, false))
        assertTrue(shouldSearchLiveTurn(true, false, false, true))
    }
}
