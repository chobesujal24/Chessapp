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
        assertEquals(2, profile.multiPv)
        assertEquals(15000, profile.moveTimeMs)

        GameReviewSpeedPreset.entries.forEach { preset ->
            val p = GameReviewAnalyzer.reviewEngineProfileFor(preset).single()
            assertEquals(StockfishProfiles.FULL_ID, p.id)
            assertEquals(EngineKind.NATIVE_STOCKFISH_UCI, p.kind)
            assertTrue(p.enabled)
            assertFalse(p.limitStrength)
            assertEquals(20, p.skillLevel)
            assertEquals(0, p.depth)
            assertEquals(2, p.multiPv)
            assertEquals(preset.moveTimeMs, p.moveTimeMs)
        }
    }
}
