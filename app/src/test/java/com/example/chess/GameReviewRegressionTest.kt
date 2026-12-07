package com.example.chess

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GameReviewRegressionTest {
    private fun moves(): List<ReviewedMove> {
        val game = PgnParser.parseSanMoveList(listOf("e4", "e5", "Nf3", "Nc6"))!!
        val before = listOf(50.0, 50.0, 40.0, 30.0)
        val after = listOf(50.0, 40.0, 30.0, 30.0)
        val accuracies = listOf(100.0, 90.0, 40.0, 100.0)
        return game.plies.mapIndexed { i, p -> ReviewedMove(
            plyIndex = p.plyIndex, mover = p.mover, move = p.move, san = p.san, uci = p.uci,
            fenBefore = p.fenBefore, fenAfter = p.fenAfter, evalBeforeCpWhite = 0, evalAfterCpWhite = 0,
            winPctBeforeWhite = before[i], winPctAfterWhite = after[i],
            moveAccuracy = accuracies[i], quality = if (i == 2) MoveQuality.BOOK else MoveQuality.GOOD,
            bestMoveUci = p.uci, bestMoveSan = p.san, bestLineUci = listOf(p.uci), bestLineSan = listOf(p.san),
            coachHeadline = "", coachExplanation = ""
        ) }
    }

    @Test fun mateZeroUsesWhiteScoreInsteadOfAlwaysBeingAWhiteWin() {
        assertEquals(0.0, GameReviewAnalyzer.winProbabilityWhite(-29000, 0), 0.0)
        assertEquals(100.0, GameReviewAnalyzer.winProbabilityWhite(29000, 0), 0.0)
        assertEquals(50.0, GameReviewAnalyzer.winProbabilityWhite(0, 0), 0.0)
        assertEquals("-M0", GameReviewAnalyzer.formatCp(-29000, 0))
    }

    @Test fun gameAggregationUsesBothSidesForVolatilityAndBookKeepsRealScore() {
        val m = moves()
        val whiteWeighted = (100.0 * 0.5 + 40.0 * 5.0) / 5.5
        val whiteHarmonic = 2.0 / (1.0 / 100.0 + 1.0 / 40.0)
        assertEquals((whiteWeighted + whiteHarmonic) / 2.0,
            GameReviewAnalyzer.computeAggregateAccuracy(m, PieceColor.WHITE), 1e-9)
        val blackWeighted = (90.0 * 5.0 + 100.0 * 0.5) / 5.5
        val blackHarmonic = 2.0 / (1.0 / 90.0 + 1.0 / 100.0)
        assertEquals((blackWeighted + blackHarmonic) / 2.0,
            GameReviewAnalyzer.computeAggregateAccuracy(m, PieceColor.BLACK), 1e-9)
        assertEquals(100.0, GameReviewAnalyzer.moveAccuracyPercent(50.0, 50.0), 0.0)
        assertEquals(64.61, GameReviewAnalyzer.moveAccuracyPercent(60.0, 50.0), 0.1)
    }

    @Test fun bookClassificationDoesNotPersistAfterLeavingKnownTheory() {
        assertTrue(OpeningExplorer.isKnownBookPrefix(listOf("e2e4", "e7e5", "g1f3")))
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("e2e4", "e7e5", "a2a3")))
        assertFalse(OpeningExplorer.isKnownBookPrefix(listOf("a2a3")))
    }

    @Test fun strictPgnRejectsInvalidMoveInsteadOfReviewingATruncatedGame() {
        assertNull(PgnParser.parsePgn("1. e4 e5 2. NotAMove Nc6 *", strict = true))
        assertEquals(4, PgnParser.parsePgn("1. e4 e5 2. Nf3 Nc6 *", strict = true)!!.plies.size)
    }

    @Test fun finalCheckmateAndHistoryRemainCorrectForBlack() = runBlocking {
        val game = PgnParser.parseSanMoveList(listOf("f3", "e5", "g4", "Qh4#"))!!
        val histories = mutableListOf<Int>()
        val result = GameReviewAnalyzer.analyzeGameWithEvaluator(game, 123, {}, { pos, history ->
            histories.add(history.size)
            val index = game.positions.indexOfFirst { it.toFen() == pos.toFen() }
            val line = if (index < game.plies.size) {
                val next = game.plies[index]
                listOf(PvLine(rank = 1, scoreCp = 0, movesUci = listOf(next.uci),
                    movesSan = listOf(next.san), bestMoveSpoken = next.san, pvSpoken = listOf(next.san), sourceEngine = "Test engine"))
            } else emptyList()
            EngineEvaluation(fen = pos.toFen(), variant = pos.variant, depth = 10, nodesEvaluated = 10,
                scoreCpWhite = if (index == game.plies.size) -29000 else 0,
                mateIn = if (index == game.plies.size) 0 else null, pvLines = line,
                activeEngineNames = if (index == game.plies.size) listOf("Local rules") else listOf("Test engine"))
        })
        assertEquals(listOf(0, 1, 2, 3, 4), histories)
        assertEquals(0.0, result.reviewedMoves.last().winPctAfterWhite, 0.0)
        assertEquals(setOf("Test engine"), result.analysisSources)
        assertEquals(10, result.minAnalysisDepth)
        assertEquals(4, result.reviewedMoves.size)
    }

    @Test fun missingEnginePvDoesNotPretendThePlayedMoveWasBest() = runBlocking {
        val game = PgnParser.parseSanMoveList(listOf("e4"))!!
        val error = runCatching {
            GameReviewAnalyzer.analyzeGameWithEvaluator(game, 1, {}, { pos, _ ->
                EngineEvaluation(fen = pos.toFen(), variant = pos.variant, depth = 1,
                    nodesEvaluated = 0, scoreCpWhite = 0)
            })
        }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
        assertTrue(error!!.message!!.contains("did not return a legal move"))
    }
    @Test fun newlyDiscoveredForcedMateIsNotIgnoredForPreviouslyTopMove() = runBlocking {
        val game = PgnParser.parseSanMoveList(listOf("e4"))!!
        val result = GameReviewAnalyzer.analyzeGameWithEvaluator(game, 7, {}, { pos, _ ->
            val after = pos.toFen() == game.positions[1].toFen()
            val pv = PvLine(rank = 1, scoreCp = 0, movesUci = listOf("e2e4"), movesSan = listOf("e4"),
                bestMoveSpoken = "e4", pvSpoken = listOf("e4"), sourceEngine = "Test engine")
            EngineEvaluation(fen = pos.toFen(), variant = pos.variant, depth = 10, nodesEvaluated = 10,
                scoreCpWhite = if (after) -28970 else 0, mateIn = if (after) -3 else null,
                pvLines = if (after) emptyList() else listOf(pv), activeEngineNames = listOf("Test engine"))
        })
        assertEquals(MoveQuality.BLUNDER, result.reviewedMoves.single().quality)
        assertTrue(result.reviewedMoves.single().expectedPointsLost > 0.4)
    }

}
