package com.example.chess

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run on actual supported Android devices; a Kotlin fallback must not pass this test. */
@RunWith(AndroidJUnit4::class)
class StockfishDeviceTest {
    @Test fun bothFlavoursReturnNativeMultipvAndCanBeSwitched() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val coordinator = MultiEngineCoordinator(context)
        try {
            val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
            for ((id, expected) in listOf("stockfish_arm64" to "Stockfish 19 Full (local)",
                    "stockfish_19_lite" to "Stockfish 19 Lite (local)",
                    "stockfish_arm64" to "Stockfish 19 Full (local)")) {
                val profile = EngineProfile(id, expected, EngineKind.NATIVE_STOCKFISH_UCI,
                    enabled = true, multiPv = 2, depth = 5, threads = 1, hashMb = 16, moveTimeMs = 5000)
                val final = withTimeout(180_000) { coordinator.evaluatePositionStream(start, listOf(profile)).toList().last() }
                assertTrue(final.isFinal)
                assertEquals(listOf(expected), final.evaluation.activeEngineNames)
                assertTrue(final.evaluation.pvLines.isNotEmpty())
                assertTrue(ChessBoardEngine.generateLegalMoves(start).any { it.uci == final.evaluation.pvLines.first().movesUci.first() })
            }
            // Review must keep Full even after the last arrow engine was Lite.
            val lite = EngineProfile(StockfishProfiles.LITE_ID, StockfishProfiles.LITE_NAME,
                EngineKind.NATIVE_STOCKFISH_UCI, multiPv = 1, depth = 3, threads = 1, hashMb = 16, moveTimeMs = 1000)
            withTimeout(180_000) { coordinator.evaluatePosition(start, listOf(lite)) }
            val reviewPosition = withTimeout(180_000) { GameReviewAnalyzer.evaluateReviewPosition(start, coordinator) }
            assertEquals(listOf(StockfishProfiles.FULL_NAME), reviewPosition.activeEngineNames)
            assertTrue(reviewPosition.depth > 0)
            assertTrue(reviewPosition.pvLines.isNotEmpty())
        } finally { coordinator.close() }
    }
}
