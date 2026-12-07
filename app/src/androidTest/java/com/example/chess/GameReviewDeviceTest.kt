package com.example.chess

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameReviewDeviceTest {
    @Test fun quickReviewCompletesWithNativeEngineAndScoresFinalMate() = runBlocking {
        val coordinator = MultiEngineCoordinator(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            val game = PgnParser.parseSanMoveList(listOf("f3", "e5", "g4", "Qh4#"))!!
            // Warm the engine first so startup/network extraction is not mistaken for per-position speed.
            withTimeout(180_000) { GameReviewAnalyzer.evaluateReviewPosition(game.positions[0], coordinator, preset = GameReviewSpeedPreset.QUICK) }
            val start = System.nanoTime()
            val review = withTimeout(60_000) {
                GameReviewAnalyzer.analyzeGame(game, coordinator, preset = GameReviewSpeedPreset.QUICK, onProgress = {})
            }
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            Log.i("GameReviewDeviceTest", "Quick review of ${game.plies.size} plies took ${elapsedMs}ms after warmup")
            assertEquals(game.plies.size, review.reviewedMoves.size)
            assertEquals(setOf(StockfishProfiles.FULL_NAME), review.analysisSources)
            assertEquals(0.0, review.reviewedMoves.last().winPctAfterWhite, 0.0)
            assertTrue(review.reviewedMoves.all { it.bestMoveUci.isNotBlank() })
            assertTrue(review.minAnalysisDepth != null && review.minAnalysisDepth!! > 0)
        } finally { coordinator.close() }
    }
}
