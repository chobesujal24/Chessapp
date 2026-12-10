package com.example.chess

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the packaged WebView worker, not the native engine or a fake worker. */
@RunWith(AndroidJUnit4::class)
class FusionStockfishDeviceTest {
    @Test fun wasmSearchAndCancellationProduceOnlyCurrentLegalMoves() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val client = FusionStockfishClient(context)
        val white = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val black = ChessBoardEngine.fromFen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1")
        val profile = EngineProfile("fusion_test", "Fusion", EngineKind.NATIVE_STOCKFISH_UCI,
            multiPv = 2, depth = 3, moveTimeMs = 5_000)
        try {
            val first = withTimeout(180_000) { client.searchStream(white, profile).toList().last() }
            assertTrue(first.isFinal)
            assertTrue(first.pvLines.size >= 2)
            val restricted = withTimeout(180_000) {
                client.searchStream(white, profile.copy(searchMoves = listOf("e2e4"))).toList().last()
            }
            assertTrue(restricted.isFinal)
            assertTrue(restricted.pvLines.isNotEmpty())
            assertTrue(restricted.pvLines.all { it.movesUci.firstOrNull() == "e2e4" })
            val interrupted = launch { client.searchStream(white, profile.copy(depth = 0, moveTimeMs = 8_000)).collect {} }
            delay(150)
            interrupted.cancelAndJoin()
            val next = withTimeout(180_000) { client.searchStream(black, profile).toList().last() }
            val legal = ChessBoardEngine.generateLegalMoves(black).map { it.uci }.toSet()
            assertTrue(next.isFinal)
            assertTrue(next.pvLines.isNotEmpty())
            assertTrue(next.pvLines.all { it.movesUci.firstOrNull() in legal })
        } finally { client.close() }
    }
}
