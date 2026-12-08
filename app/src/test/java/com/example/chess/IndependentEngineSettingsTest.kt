package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class IndependentEngineSettingsTest {
    @Test fun reviewUsesFullStrengthWithDepthTargetsAndMultiThreading() {
        val profile = GameReviewAnalyzer.reviewEngineProfile.single()
        assertEquals(StockfishProfiles.FULL_ID, profile.id)
        assertEquals(EngineKind.NATIVE_STOCKFISH_UCI, profile.kind)
        assertTrue(profile.enabled)
        assertFalse(profile.limitStrength)
        assertEquals(20, profile.skillLevel)
        assertEquals(GameReviewSpeedPreset.MAXIMUM.targetDepth, profile.depth)
        assertEquals(2, profile.multiPv)
        assertEquals(GameReviewSpeedPreset.MAXIMUM.moveTimeMs, profile.moveTimeMs)
        assertTrue(profile.threads in 1..4)

        GameReviewSpeedPreset.entries.forEach { preset ->
            val p = GameReviewAnalyzer.reviewEngineProfileFor(preset, threads = 4, hashMb = 128).single()
            assertEquals(StockfishProfiles.FULL_ID, p.id)
            assertEquals(EngineKind.NATIVE_STOCKFISH_UCI, p.kind)
            assertTrue(p.enabled)
            assertFalse(p.limitStrength)
            assertEquals(20, p.skillLevel)
            assertEquals(preset.targetDepth, p.depth)
            assertTrue(p.depth in 12..24)
            assertEquals(2, p.multiPv)
            assertEquals(4, p.threads)
            assertEquals(128, p.hashMb)
            assertEquals(preset.moveTimeMs, p.moveTimeMs)
            assertTrue(p.moveTimeMs <= 8000)
        }

        assertEquals(1, GameReviewAnalyzer.defaultReviewThreads(1))
        assertEquals(1, GameReviewAnalyzer.defaultReviewThreads(2))
        assertEquals(2, GameReviewAnalyzer.defaultReviewThreads(4))
        assertEquals(3, GameReviewAnalyzer.defaultReviewThreads(6))
        assertEquals(4, GameReviewAnalyzer.defaultReviewThreads(8))
        assertEquals(4, GameReviewAnalyzer.defaultReviewThreads(16))
        assertEquals(1, GameReviewAnalyzer.reviewThreadsFor(0))
        assertEquals(4, GameReviewAnalyzer.reviewThreadsFor(8))
        assertEquals(32, GameReviewAnalyzer.reviewHashMbFor(16))
        assertEquals(128, GameReviewAnalyzer.reviewHashMbFor(256))
    }
}
