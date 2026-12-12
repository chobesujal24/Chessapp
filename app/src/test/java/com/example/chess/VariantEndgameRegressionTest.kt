package com.example.chess

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VariantEndgameRegressionTest {
    private data class Finish(val variant: ChessVariant, val fen: String, val uci: String, val san: String, val winner: PieceColor)

    private val finishes = listOf(
        Finish(ChessVariant.ATOMIC, "4k2r/5p2/8/8/8/8/B7/4K3 w k - 0 1", "a2f7", "Bxf7#", PieceColor.WHITE),
        Finish(ChessVariant.THREE_CHECK, "7k/8/8/8/8/8/5R2/K7 w - - 1+3 0 25", "f2h2", "Rh2#", PieceColor.WHITE),
        Finish(ChessVariant.KING_OF_THE_HILL, "7k/8/8/8/8/4K3/8/8 w - - 99 50", "e3e4", "Ke4#", PieceColor.WHITE),
        Finish(ChessVariant.RACING_KINGS, "8/7k/8/8/8/8/8/K7 b - - 0 1", "h7h8", "Kh8#", PieceColor.BLACK),
        Finish(ChessVariant.HORDE, "7k/8/8/8/8/1p6/2P5/8 b - - 0 1", "b3c2", "bxc2#", PieceColor.BLACK),
        // In Antichess, taking the last enemy piece or leaving the opponent blocked loses.
        Finish(ChessVariant.ANTICHESS, "8/8/2n5/4N3/8/8/8/8 w - - 7 46", "e5c6", "Nxc6#", PieceColor.BLACK),
        Finish(ChessVariant.ANTICHESS, "8/5p2/5P2/8/r1P5/8/8/7b b - - 0 33", "a4c4", "Rxc4#", PieceColor.WHITE)
    )
    private val local = EngineProfile("local", "Local", EngineKind.FAIRY_VARIANT, multiPv = 1, depth = 2)

    @Test fun decisiveMovesEndPlayAndRoundTripInSan() {
        for ((variant, fen, uci, san, winner) in finishes) {
            val pos = ChessBoardEngine.fromFen(fen, variant)
            val move = ChessBoardEngine.generateLegalMoves(pos).single { it.uci == uci }
            assertEquals(variant.name, san, ChessBoardEngine.moveToSan(pos, move))
            assertEquals(move, PgnParser.resolveMoveToken(pos, san))
            val next = ChessBoardEngine.applyMoveUnchecked(pos, move)
            assertEquals(winner, ChessBoardEngine.evaluateGameStatus(next, emptyList()).winner)
            assertTrue(variant.name, ChessBoardEngine.generateLegalMoves(next).isEmpty())
        }
    }

    @Test fun localSearchScoresOneMoveFinishesAtBothDepthsWithoutInventingReplies() = runBlocking {
        val engine = MultiEngineCoordinator()
        try {
            for ((variant, fen, uci, _, winner) in finishes) {
                val pos = ChessBoardEngine.fromFen(fen, variant)
                val sign = if (winner == PieceColor.WHITE) 1 else -1
                for (depth in 1..2) {
                    val eval = engine.evaluatePosition(pos, listOf(local.copy(depth = depth)))
                    val label = "$variant at depth $depth"
                    assertEquals(label, sign, eval.mateIn)
                    assertTrue(label, eval.pvLines.single().movesSan.single().endsWith('#'))
                    assertNull(label, eval.opponentReplyUci)
                }
                val end = ChessBoardEngine.applyMove(pos, ChessMove.fromUci(uci)!!)!!
                val terminal = engine.evaluatePosition(end, listOf(local))
                assertEquals(variant.name, sign * MultiEngineCoordinator.MATE_SCORE, terminal.scoreCpWhite)
                assertTrue(variant.name, terminal.pvLines.isEmpty())
            }
        } finally { engine.close() }
    }

    @Test fun forcedVariantRepliesAreNotCutOffAtTheQuiescenceHorizon() {
        val engine = MultiEngineCoordinator()
        try {
            val coordinatorClass = MultiEngineCoordinator::class.java
            val contextClass = Class.forName("${coordinatorClass.name}\$SearchContext")
            val context = contextClass.declaredConstructors.single { it.parameterCount == 6 }.apply {
                isAccessible = true
            }.newInstance(0L, Long.MAX_VALUE, false, 0, emptyMap<Long, Int>(), HashMap<Long, Int>())
            val quiescence = coordinatorClass.declaredMethods.single {
                it.name == "quiescenceSearch" && it.parameterCount == 7
            }.apply { isAccessible = true }

            fun score(fen: String, variant: ChessVariant) = quiescence.invoke(
                engine, context, ChessBoardEngine.fromFen(fen, variant), -30_000, 30_000, 0, 0, false
            ) as Int

            // White is already on the eighth rank. At the horizon Black must play Kc8! to draw.
            assertEquals(0, score("K7/2k5/8/8/8/8/8/8 b - - 0 1", ChessVariant.RACING_KINGS))
            // Antichess must capture even when the only capture loses by taking Black's last piece.
            assertTrue(score("8/8/2n5/4N3/8/8/8/8 w - - 7 46", ChessVariant.ANTICHESS) < -MultiEngineCoordinator.MATE_THRESHOLD)
        } finally { engine.close() }
    }

    @Test fun racingKingsAllowsBlackOneEqualizingReplyAndThenStops() = runBlocking {
        val engine = MultiEngineCoordinator()
        try {
            val pos = ChessBoardEngine.fromFen("8/K6k/8/8/8/8/8/8 w - - 0 1", ChessVariant.RACING_KINGS)
            val first = engine.evaluatePosition(pos, listOf(local.copy(depth = 1, searchMoves = listOf("a7a8"))))
            assertEquals(0, first.scoreCpWhite)
            assertEquals(2, first.pvLines.single().movesSan.size)
            val white = PgnParser.resolveMoveToken(pos, "Ka8")!!
            assertEquals("Ka8", ChessBoardEngine.moveToSan(pos, white))
            val reply = ChessBoardEngine.applyMoveUnchecked(pos, white)
            val eval = engine.evaluatePosition(reply, listOf(local))
            assertEquals(0, eval.scoreCpWhite)
            assertNull(eval.mateIn)
            assertTrue(eval.pvLines.single().movesSan.single() in listOf("Kg8", "Kh8"))
            val drawn = ChessBoardEngine.applyMove(reply, ChessMove.fromUci("h7h8")!!)!!
            assertEquals(GameTermination.VARIANT_DRAW, ChessBoardEngine.evaluateGameStatus(drawn, emptyList()).termination)
            assertTrue(ChessBoardEngine.generateLegalMoves(drawn).isEmpty())
            assertTrue(engine.evaluatePosition(drawn, listOf(local)).pvLines.isEmpty())
        } finally { engine.close() }
    }

    @Test fun crazyhouseSearchDoesNotApplyTheFiftyMoveRule() = runBlocking {
        val engine = MultiEngineCoordinator()
        try {
            val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3[] w - - 100 51", ChessVariant.CRAZYHOUSE)
            for (depth in 1..2) {
                val eval = engine.evaluatePosition(pos, listOf(local.copy(depth = depth)))
                assertTrue(eval.scoreCpWhite > 300)
            }
        } finally { engine.close() }
    }

    @Test fun finishedDrawsDoNotProduceSuggestionsOrOverrideMate() = runBlocking {
        val engine = MultiEngineCoordinator()
        try {
            val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 0 1")
            val draws = listOf(
                engine.evaluatePosition(pos.copy(halfMoveClock = 100), listOf(local)),
                engine.evaluatePosition(pos, listOf(local), positionHistory = listOf(pos, pos)),
                engine.evaluatePosition(ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/2B1K3 w - - 0 1"), listOf(local))
            )
            for (draw in draws) {
                assertEquals(0, draw.scoreCpWhite)
                assertNull(draw.mateIn)
                assertTrue(draw.pvLines.isEmpty())
            }
            val mate = ChessBoardEngine.fromFen("7k/5Q2/6K1/8/8/8/8/8 w - - 99 50")
            val eval = engine.evaluatePosition(mate, listOf(local.copy(skillLevel = 3)))
            assertEquals(1, eval.mateIn)
            assertEquals(MultiEngineCoordinator.MATE_SCORE - 1, eval.scoreCpWhite)
        } finally { engine.close() }
    }

    @Test fun thirdCheckEndsExternalLinesButEarlierChecksDoNot() {
        val pos = ChessBoardEngine.fromFen("7k/8/8/8/8/8/5R2/K7 w - - 1+3 0 25", ChessVariant.THREE_CHECK)
        val line = "info depth 5 score mate 1 pv f2h2 h8g7"
        val pv = PersistentUciWsClient.parseUciInfoLine(line, pos, "test")!!.pvLine
        assertEquals(listOf("Rh2#"), pv.movesSan)
        assertEquals(listOf("Rook to h2 game over"), pv.pvSpoken)
        assertEquals("King to e4 game over", ChessBoardEngine.sanToSpoken("Ke4#", ChessVariant.KING_OF_THE_HILL))
        assertEquals("Queen to h4 checkmate", ChessBoardEngine.sanToSpoken("Qh4#"))
        val earlier = PersistentUciWsClient.parseUciInfoLine(line, pos.copy(whiteChecksGiven = 1), "test")!!.pvLine
        assertEquals(listOf("Rh2+", "Kg7"), earlier.movesSan)
    }
}
