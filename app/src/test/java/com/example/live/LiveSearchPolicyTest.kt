package com.example.live

import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.EngineEvaluation
import com.example.chess.PvLine
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.PieceColor
import com.example.chess.Square
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSearchPolicyTest {
    @Test fun futureReplayChecksLegalityAndSupportsSafeHypotheticalTurns() {
        val start = ChessBoardEngine.STANDARD_START_FEN
        val frames = replayLiveLine(start, listOf("e2e4", "e7e5", "g1f3", "e1e8"), 10)
        assertEquals(4, frames.size)
        assertEquals(PieceColor.BLACK, frames.last().sideToMove)
        assertEquals(2, replayLiveLine(start, listOf("e7e5"), 1).size)
        assertEquals(1, replayLiveLine(start, listOf("e2e5"), 10).size)
        assertEquals(2, replayLiveLine(start, listOf("e2e4", "e7e5"), 0).size)
    }
    @Test fun hypotheticalTurnAndPressedPieceUseSafePosition() {
        val start = ChessBoardEngine.fromFen(ChessBoardEngine.STANDARD_START_FEN, ChessVariant.STANDARD)
        val black = liveSearchPosition(start, Square.fromAlgebraic("e7"), false, PieceColor.WHITE)!!
        assertEquals(PieceColor.BLACK, black.sideToMove)
        assertNull(black.enPassantSquare)
        assertEquals(PieceColor.BLACK, liveSearchPosition(start, null, true, PieceColor.BLACK)!!.sideToMove)
        assertEquals(PieceColor.WHITE, liveSearchPosition(start, null, false, PieceColor.BLACK)!!.sideToMove)
        assertNull(liveSearchPosition(start, Square.fromAlgebraic("e4"), false, PieceColor.WHITE))
        val inCheck = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/4r3/4K3 w - - 0 1", ChessVariant.STANDARD)
        assertNull(liveSearchPosition(inCheck, null, true, PieceColor.BLACK))
    }
    @Test fun presetSelectsLiteWhenAvailable() {
        val full = EngineProfile(id = "stockfish_arm64", name = "Full", kind = EngineKind.NATIVE_STOCKFISH_UCI)
        val lite = full.copy(id = "stockfish_19_lite", name = "Lite", enabled = false)
        val profiles = lowLatencyProfiles(listOf(full, lite))
        assertFalse(profiles[0].enabled)
        assertTrue(profiles[1].enabled)
        assertEquals(50, profiles[1].moveTimeMs)
        assertEquals(50_000L, profiles[1].searchNodes)
    }

    @Test fun lowLatencyPresetOnlyChangesEnabledNativeProfiles() {
        val native = EngineProfile(id = "native", name = "Native", kind = EngineKind.NATIVE_STOCKFISH_UCI)
        val fast = lowLatencyNativeProfile(native)
        assertEquals(1, fast.threads)
        assertEquals(32, fast.hashMb)
        assertEquals(1, fast.multiPv)
        assertEquals(8, fast.depth)
        assertEquals(50_000L, fast.searchNodes)
        assertEquals(50, fast.moveTimeMs)
        val disabled = native.copy(enabled = false)
        assertEquals(disabled, lowLatencyNativeProfile(disabled))
        val remote = native.copy(kind = EngineKind.EXTERNAL_WS)
        assertEquals(remote, lowLatencyNativeProfile(remote))
    }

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

    @Test fun offTurnDisplayKeepsEnabledPredictionsButHidesEngineLines() {
        val line = PvLine(rank = 1, scoreCp = 0, movesUci = listOf("e7e5"), movesSan = listOf("e5"),
            bestMoveSpoken = "e5", pvSpoken = listOf("e5"))
        val eval = EngineEvaluation(fen = ChessBoardEngine.STANDARD_START_FEN, variant = ChessVariant.STANDARD,
            depth = 4, nodesEvaluated = 1, scoreCpWhite = 0, pvLines = listOf(line), fusionObjectiveLines = listOf(line),
            opponentReplyUci = "e7e5", opponentReplySan = "e5", premoveUci = "g1f3", premoveSan = "Nf3",
            maiaPredictionUci = "e7e5")
        assertNull(offTurnPredictions(eval, false, false))
        val premove = offTurnPredictions(eval, true, false)!!
        assertTrue(premove.pvLines.isEmpty())
        assertTrue(premove.fusionObjectiveLines.isEmpty())
        assertEquals("g1f3", premove.premoveUci)
        assertNull(premove.opponentReplyUci)
        assertNull(premove.maiaPredictionUci)
        val opponent = offTurnPredictions(eval, false, true)!!
        assertEquals("e7e5", opponent.opponentReplyUci)
        assertNull(opponent.premoveUci)
        val both = offTurnPredictions(eval, true, true)!!
        assertEquals("e7e5", both.opponentReplyUci)
        assertEquals("g1f3", both.premoveUci)
    }

    @Test fun ownTurnPolicyPreservesPremoveAndOpponentGuessSearches() {
        assertTrue(shouldSearchLiveTurn(false, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, true, false, false))
        assertFalse(shouldSearchLiveTurn(true, false, false, false))
        assertTrue(shouldSearchLiveTurn(true, false, true, false))
        assertTrue(shouldSearchLiveTurn(true, false, false, true))
        assertTrue(shouldSearchLiveTurn(true, false, true, true))
    }
}
