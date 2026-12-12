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

    @Test fun reviewSearchAdjudicatesDrawsBeforeOpeningNativeEngine() = runBlocking {
        val coordinator = MultiEngineCoordinator()
        try {
            val winningMaterial = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 100 51")
            val fiftyMove = coordinator.evaluateForGameReview(winningMaterial, EngineProfile(
                StockfishProfiles.FULL_ID, StockfishProfiles.FULL_NAME,
                EngineKind.NATIVE_STOCKFISH_UCI, moveTimeMs = 150
            ), emptyList())
            assertEquals(0, fiftyMove.scoreCpWhite)
            assertNull(fiftyMove.mateIn)
            assertTrue(fiftyMove.pvLines.isEmpty())
            assertEquals(listOf("Local rules"), fiftyMove.activeEngineNames)

            val insufficient = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/2B1K3 w - - 0 1")
            val deadPosition = coordinator.evaluateForGameReview(insufficient,
                EngineProfile(StockfishProfiles.FULL_ID, StockfishProfiles.FULL_NAME,
                    EngineKind.NATIVE_STOCKFISH_UCI), emptyList())
            assertEquals(0, deadPosition.scoreCpWhite)
            assertNull(deadPosition.mateIn)
            assertTrue(deadPosition.pvLines.isEmpty())

            val repeated = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 0 1")
            val repetitionDraw = coordinator.evaluateForGameReview(repeated,
                EngineProfile(StockfishProfiles.FULL_ID, StockfishProfiles.FULL_NAME,
                    EngineKind.NATIVE_STOCKFISH_UCI), listOf(repeated, repeated.copy(fullMoveNumber = 23)))
            assertEquals(0, repetitionDraw.scoreCpWhite)
            assertNull(repetitionDraw.mateIn)
            assertTrue(repetitionDraw.pvLines.isEmpty())
        } finally { coordinator.close() }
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

    @Test fun reversibleHistorySuffixStopsAtLastIrreversibleMove() {
        val game = PgnParser.parseSanMoveList(listOf("e4", "e5", "Nf3", "Nc6", "Bb5"))!!
        // After 1...e5 (pawn move), halfMoveClock is 0 so no prior position can repeat.
        assertTrue(NativeStockfishClient.reversibleHistorySuffix(game.positions[2], game.positions.take(2)).isEmpty())
        // After 3.Bb5 (3 reversible moves since 1...e5), suffix starts at position after 1...e5.
        val suffix = NativeStockfishClient.reversibleHistorySuffix(game.positions[5], game.positions.take(5))
        assertEquals(3, suffix.size)
        assertEquals(game.positions[2].toFen(), suffix.first().toFen())
        assertEquals(game.positions[4].toFen(), suffix.last().toFen())
    }

    @Test fun normalizeBestMoveResolvesKingToRookCastling() {
        val pos = ChessBoardEngine.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        assertEquals("e1g1", NativeStockfishClient.normalizeBestMove("e1h1", legal))
        assertEquals("e1c1", NativeStockfishClient.normalizeBestMove("e1a1", legal))
        assertEquals("e1g1", NativeStockfishClient.normalizeBestMove("e1g1", legal))
        assertNull(NativeStockfishClient.normalizeBestMove("(none)", legal))
    }

    @Test fun skipForcedMovesAvoidsRedundantSearchAndPreservesMateDistance() = runBlocking {
        // After 1. Rd8+, Black has only one legal move: 1... Kf7 (g8f7).
        val pgn = "[FEN \"6k1/6pp/8/8/8/8/8/3R2K1 w - - 0 1\"]\n\n1. Rd8+ Kf7 2. Rd7+ *"
        val game = PgnParser.parsePgn(pgn, strict = true)!!
        assertEquals(1, ChessBoardEngine.generateLegalMoves(game.positions[1]).size)
        val evaluatedIndices = mutableListOf<Int>()
        val result = GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = game,
            sessionId = 42L,
            preset = GameReviewSpeedPreset.BALANCED,
            skipForcedMoves = true,
            resumeFrom = emptyList(),
            onProgress = {}
        ) { pos, _ ->
            val idx = game.positions.indexOfFirst { it.toFen() == pos.toFen() }
            evaluatedIndices.add(idx)
            val firstMove = ChessBoardEngine.generateLegalMoves(pos).first()
            val uci = if (idx < game.plies.size) game.plies[idx].uci else firstMove.uci
            val san = if (idx < game.plies.size) game.plies[idx].san else ChessBoardEngine.moveToSan(pos, firstMove)
            EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 18, nodesEvaluated = 1000,
                scoreCpWhite = 520,
                pvLines = listOf(PvLine(1, 520, null, listOf(uci), listOf(san), san, listOf(san), "Test engine")),
                activeEngineNames = listOf("Test engine")
            )
        }
        // Position index 1 (forced Kf7) must not trigger a separate engine call.
        assertEquals(listOf(0, 2, 3), evaluatedIndices)
        assertEquals(3, result.reviewedMoves.size)
        assertEquals("g8f7", result.reviewedMoves[1].bestMoveUci)
        assertEquals(100.0, result.reviewedMoves[1].moveAccuracy, 1e-6)

        // Check mate-in-N propagation on forced moves.
        val mateInOneAfterBlack = EngineEvaluation(
            fen = game.positions[2].toFen(), variant = ChessVariant.STANDARD, depth = 12,
            nodesEvaluated = 100, scoreCpWhite = 28990, mateIn = 1, activeEngineNames = listOf("Test engine")
        )
        val forcedKf7 = ChessBoardEngine.generateLegalMoves(game.positions[1]).single()
        val derivedBlack = GameReviewAnalyzer.deriveForcedMoveEval(game.positions[1], forcedKf7, mateInOneAfterBlack)
        assertEquals(1, derivedBlack.mateIn)
        assertEquals(13, derivedBlack.depth)
    }

    @Test fun selectiveSecondLineRunsOnlyForGreatCandidatesAndSkipsBookMoves() = runBlocking {
        // Non-book game: 1. a3 (top -> probe, big gap -> GREAT), 1... a6 (not top -> skip probe), 2. h3 (top -> probe, small gap -> BEST)
        val nonBook = PgnParser.parseSanMoveList(listOf("a3", "a6", "h3"))!!
        val probedPlies = mutableListOf<Int>()
        val result = GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = nonBook,
            sessionId = 99L,
            preset = GameReviewSpeedPreset.BALANCED,
            skipForcedMoves = false,
            resumeFrom = emptyList(),
            secondLineEvaluator = { pos, history ->
                probedPlies.add(history.size)
                if (history.size == 0) {
                    EngineEvaluation(
                        fen = pos.toFen(), variant = pos.variant, depth = 16, nodesEvaluated = 500, scoreCpWhite = 260,
                        pvLines = listOf(
                            PvLine(1, 260, null, listOf("a2a3"), listOf("a3"), "a3", listOf("a3"), "Test engine"),
                            PvLine(2, 0, null, listOf("e2e4"), listOf("e4"), "e4", listOf("e4"), "Test engine")
                        ),
                        activeEngineNames = listOf("Test engine")
                    )
                } else {
                    EngineEvaluation(
                        fen = pos.toFen(), variant = pos.variant, depth = 16, nodesEvaluated = 500, scoreCpWhite = 10,
                        pvLines = listOf(
                            PvLine(1, 10, null, listOf("h2h3"), listOf("h3"), "h3", listOf("h3"), "Test engine"),
                            PvLine(2, 5, null, listOf("e2e4"), listOf("e4"), "e4", listOf("e4"), "Test engine")
                        ),
                        activeEngineNames = listOf("Test engine")
                    )
                }
            },
            onProgress = {}
        ) { pos, history ->
            val idx = history.size
            val best = when (idx) {
                0 -> "a2a3" to "a3"
                1 -> "e7e5" to "e5" // played a6 is NOT top engine move
                else -> "h2h3" to "h3"
            }
            val cp = when (idx) {
                0 -> 260
                1 -> 260
                else -> 340
            }
            EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 18, nodesEvaluated = 1000, scoreCpWhite = cp,
                pvLines = listOf(PvLine(1, cp, null, listOf(best.first), listOf(best.second), best.second, listOf(best.second), "Test engine")),
                activeEngineNames = listOf("Test engine")
            )
        }
        assertEquals(listOf(0, 2), probedPlies)
        assertEquals(MoveQuality.GREAT, result.reviewedMoves[0].quality)
        assertEquals(MoveQuality.BEST, result.reviewedMoves[2].quality)

        // Known book line: even when playing the top move every ply, second-line probe is skipped.
        val bookGame = PgnParser.parseSanMoveList(listOf("e4", "e5", "Nf3"))!!
        var bookProbes = 0
        GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = bookGame,
            sessionId = 100L,
            preset = GameReviewSpeedPreset.BALANCED,
            skipForcedMoves = false,
            resumeFrom = emptyList(),
            secondLineEvaluator = { _, _ -> bookProbes++; null },
            onProgress = {}
        ) { pos, history ->
            val idx = history.size
            val uci = if (idx < bookGame.plies.size) bookGame.plies[idx].uci else "b8c6"
            val san = if (idx < bookGame.plies.size) bookGame.plies[idx].san else "Nc6"
            EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 16, nodesEvaluated = 1000, scoreCpWhite = 20,
                pvLines = listOf(PvLine(1, 20, null, listOf(uci), listOf(san), san, listOf(san), "Test engine")),
                activeEngineNames = listOf("Test engine")
            )
        }
        assertEquals(0, bookProbes)
    }

    @Test fun resumeFromPreservesCompletedPliesWithoutReevaluatingThem() = runBlocking {
        val game = PgnParser.parseSanMoveList(listOf("e4", "e5", "Nf3", "Nc6"))!!
        val initial = GameReviewAnalyzer.analyzeGameWithEvaluator(game, 1L, {}, { pos, history ->
            val idx = history.size
            val uci = if (idx < game.plies.size) game.plies[idx].uci else "f1b5"
            val san = if (idx < game.plies.size) game.plies[idx].san else "Bb5"
            EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 14, nodesEvaluated = 500, scoreCpWhite = 15,
                pvLines = listOf(PvLine(1, 15, null, listOf(uci), listOf(san), san, listOf(san), "Test engine")),
                activeEngineNames = listOf("Test engine")
            )
        })
        val partial = initial.reviewedMoves.take(2)
        val resumedIndices = mutableListOf<Int>()
        val resumed = GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = game,
            sessionId = 2L,
            preset = GameReviewSpeedPreset.BALANCED,
            skipForcedMoves = false,
            resumeFrom = partial,
            initialSources = setOf("Test engine"),
            initialMinDepth = 14,
            initialMaxDepth = 16,
            onProgress = {}
        ) { pos, history ->
            val idx = history.size
            resumedIndices.add(idx)
            val uci = if (idx < game.plies.size) game.plies[idx].uci else "f1b5"
            val san = if (idx < game.plies.size) game.plies[idx].san else "Bb5"
            EngineEvaluation(
                fen = pos.toFen(), variant = pos.variant, depth = 18, nodesEvaluated = 900, scoreCpWhite = 25,
                pvLines = listOf(PvLine(1, 25, null, listOf(uci), listOf(san), san, listOf(san), "Test engine")),
                activeEngineNames = listOf("Test engine")
            )
        }
        assertEquals(listOf(2, 3, 4), resumedIndices)
        assertEquals(4, resumed.reviewedMoves.size)
        assertEquals(partial, resumed.reviewedMoves.take(2))
        assertEquals(14, resumed.minAnalysisDepth)
        assertEquals(18, resumed.maxAnalysisDepth)
        assertEquals(setOf("Test engine"), resumed.analysisSources)
        assertFalse(resumed.isAnalyzing)
    }

}
