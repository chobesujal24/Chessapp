package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class StudioMoveAnalysisTest {
    private val line = PvLine(rank = 1, scoreCp = 40, movesUci = listOf("e2e4"),
        movesSan = listOf("e4"), bestMoveSpoken = "e4", pvSpoken = listOf("e4"))
    private fun eval(cp: Int, source: String = "Stockfish 19 Full (local)", pv: Boolean = true) = EngineEvaluation(
        fen = "test", variant = ChessVariant.STANDARD, depth = 12, nodesEvaluated = 1,
        scoreCpWhite = cp, activeEngineNames = listOf(source), pvLines = if (pv) listOf(line) else emptyList())

    @Test fun missingOrDifferentSearchDoesNotProduceAMisleadingBadge() {
        assertNull(StudioMoveAnalysis.classify(null, eval(0), PieceColor.WHITE, "e2e4"))
        assertNull(StudioMoveAnalysis.classify(eval(0, pv = false), eval(0), PieceColor.WHITE, "e2e4"))
        assertNull(StudioMoveAnalysis.classify(eval(0), eval(0, "Local Kotlin search"), PieceColor.WHITE, "e2e4"))
        assertNull(StudioMoveAnalysis.classify(eval(0), eval(0, pv = false), PieceColor.WHITE, "e2e4"))
    }

    @Test fun badgesRespectMoverDirectionAndDontInventBrilliancy() {
        assertEquals(MoveQuality.BEST, StudioMoveAnalysis.classify(eval(0), eval(300), PieceColor.WHITE, "e2e4"))
        assertEquals(MoveQuality.BLUNDER, StudioMoveAnalysis.classify(eval(0), eval(-300), PieceColor.WHITE, "d2d4"))
        assertEquals(MoveQuality.BLUNDER, StudioMoveAnalysis.classify(eval(0), eval(300), PieceColor.BLACK, "d7d5"))
        assertEquals(MoveQuality.BEST, StudioMoveAnalysis.classify(eval(0), eval(29000, "Local rules", false), PieceColor.WHITE, "e2e4"))
    }

    @Test fun mateZeroUsesWhiteOrientedScore() {
        assertFalse(GameReviewAnalyzer.mateIsWhiteWin(-29000, 0))
        assertTrue(GameReviewAnalyzer.mateIsWhiteWin(29000, 0))
        assertTrue(GameReviewAnalyzer.mateIsWhiteWin(0, 3))
        assertFalse(GameReviewAnalyzer.mateIsWhiteWin(0, -3))
    }
}
