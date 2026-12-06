package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class IndependentEngineSettingsTest {
    @Test fun reviewUsesFullStrengthWithoutDepthCapOrUserProfiles() {
        val profile = GameReviewAnalyzer.reviewEngineProfile.single()
        assertEquals(StockfishProfiles.FULL_ID, profile.id)
        assertEquals(EngineKind.NATIVE_STOCKFISH_UCI, profile.kind)
        assertTrue(profile.enabled)
        assertFalse(profile.limitStrength)
        assertEquals(20, profile.skillLevel)
        assertEquals(0, profile.depth)
        assertEquals(1, profile.multiPv)
        assertEquals(15000, profile.moveTimeMs)
    }
}
