package com.example.chess

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            val restricted = EngineProfile(StockfishProfiles.LITE_ID, StockfishProfiles.LITE_NAME,
                EngineKind.NATIVE_STOCKFISH_UCI, multiPv = 2, depth = 3, threads = 1, hashMb = 16,
                moveTimeMs = 1000, searchMoves = listOf("e2e3", "e2e4"))
            val demand = withTimeout(180_000) { coordinator.evaluatePositionStream(start, listOf(restricted)).toList().last() }
            assertTrue(demand.isFinal)
            assertTrue(demand.evaluation.pvLines.isNotEmpty())
            assertTrue(demand.evaluation.pvLines.all { it.movesUci.firstOrNull() in restricted.searchMoves })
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

    /** A cancelled search's late bestmove must never become the next position's result. */
    @Test fun cancelledSearchesNeverLeakIntoNextPosition() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val coordinator = MultiEngineCoordinator(context)
        try {
            // White's and Black's first moves share no UCI strings, so a leaked bestmove is detectable.
            val positions = listOf(
                ChessBoardEngine.initialPosition(ChessVariant.STANDARD),
                ChessBoardEngine.fromFen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1")
            )
            val slow = EngineProfile(StockfishProfiles.FULL_ID, StockfishProfiles.FULL_NAME,
                EngineKind.NATIVE_STOCKFISH_UCI, enabled = true, multiPv = 1, depth = 0,
                threads = 1, hashMb = 16, moveTimeMs = 5000)
            val quick = slow.copy(moveTimeMs = 400)
            withTimeout(180_000) { coordinator.evaluatePositionStream(positions[0], listOf(quick)).toList().last() }
            withTimeout(600_000) {
                repeat(30) { round ->
                    val cancelledPos = positions[round % 2]
                    val nextPos = positions[(round + 1) % 2]
                    val search = launch(Dispatchers.Default) {
                        coordinator.evaluatePositionStream(cancelledPos, listOf(slow)).collect { }
                    }
                    delay(250L + (round % 3) * 25L)
                    search.cancelAndJoin()
                    val final = coordinator.evaluatePositionStream(nextPos, listOf(quick)).toList().last()
                    assertTrue(final.isFinal)
                    assertEquals(listOf(StockfishProfiles.FULL_NAME), final.evaluation.activeEngineNames)
                    val best = final.evaluation.pvLines.first().movesUci.first()
                    assertTrue("round $round: $best illegal in new position",
                        ChessBoardEngine.generateLegalMoves(nextPos).any { it.uci == best })
                    assertFalse("round $round: $best leaked from cancelled search",
                        ChessBoardEngine.generateLegalMoves(cancelledPos).any { it.uci == best })
                }
            }
        } finally { coordinator.close() }
    }
}
