package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class StudioPersistenceRegressionTest {
    private fun records(start: ChessPosition, vararg ucis: String): List<MoveRecord> {
        var pos = start
        return ucis.mapIndexed { index, uci ->
            val move = ChessBoardEngine.generateLegalMoves(pos).first { it.uci == uci }
            val san = ChessBoardEngine.moveToSan(pos, move)
            pos = ChessBoardEngine.applyMoveUnchecked(pos, move)
            MoveRecord(index + 1, uci, san, pos.toFen(), 0, MoveQuality.GOOD)
        }
    }

    @Test fun customBlackToMoveAndChess960PgnRoundTrip() {
        val start = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3 b - - 7 42")
        val moves = records(start, "e8d7", "a1a2")
        val pgn = ChessBoardEngine.buildPgn(moves, startPosition = start, result = "1-0")
        assertTrue(pgn.contains("[SetUp \"1\"]"))
        assertTrue(pgn.contains("[FEN \"${start.toFen()}\"]"))
        assertTrue(pgn.contains("42... Kd7 43. Ra2"))
        val parsed = PgnParser.parsePgn(pgn, strict = true)!!
        assertEquals(start.toFen(), parsed.startPosition.toFen())
        assertEquals(moves.map { it.uci }, parsed.plies.map { it.uci })
        assertEquals("1-0", parsed.result)

        val start960 = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/2K2R2 w K - 0 1", ChessVariant.CHESS960)
        val moves960 = records(start960, "c1f1")
        val pgn960 = ChessBoardEngine.buildPgn(moves960, ChessVariant.CHESS960, startPosition = start960)
        val parsed960 = PgnParser.parsePgn(pgn960, strict = true)!!
        assertEquals(start960.toFen(), parsed960.startPosition.toFen())
        assertEquals(moves960.map { it.uci }, parsed960.plies.map { it.uci })
    }

    @Test fun strictPgnRejectsConflictingOrInvalidResults() {
        assertNull(PgnParser.parsePgn("[Result \"1-0\"]\n\n1. e4 0-1", strict = true))
        assertNull(PgnParser.parsePgn("[Result \"unknown\"]\n\n1. e4 *", strict = true))
        assertNotNull(PgnParser.parsePgn("[Result \"1-0\"]\n\n1. e4 1-0", strict = true))
    }

    @Test fun playableFenRejectsOpponentInCheckAndNeverAllowsKingCapture() {
        val fen = "4k3/4Q3/8/8/8/8/8/4K3 w - - 0 1"
        assertNotNull(FenValidation.parse(fen, ChessVariant.STANDARD)) // Live observations may reconcile turn.
        assertNull(FenValidation.parsePlayable(fen, ChessVariant.STANDARD))
        assertNull(PgnParser.parsePgn("[FEN \"$fen\"]\n\n1. Qxe8 *", strict = true))
        val position = ChessBoardEngine.fromFen(fen)
        assertFalse(ChessBoardEngine.generateLegalMoves(position).any { it.uci == "e7e8" })
    }

    @Test fun racingKingsWhiteWinsUnlessBlackCanReachEighthImmediately() {
        val won = ChessBoardEngine.fromFen("K7/8/8/8/8/8/8/7k b - - 0 1", ChessVariant.RACING_KINGS)
        assertEquals(GameTermination.VARIANT_WIN, ChessBoardEngine.evaluateGameStatus(won, emptyList()).termination)
        assertEquals(PieceColor.WHITE, ChessBoardEngine.evaluateGameStatus(won, emptyList()).winner)
        val canDraw = ChessBoardEngine.fromFen("K7/7k/8/8/8/8/8/8 b - - 0 1", ChessVariant.RACING_KINGS)
        assertEquals(GameTermination.ONGOING, ChessBoardEngine.evaluateGameStatus(canDraw, emptyList()).termination)
        val drawMove = ChessBoardEngine.generateLegalMoves(canDraw).first { it.uci == "h7h8" }
        assertEquals(GameTermination.VARIANT_DRAW, ChessBoardEngine.evaluateGameStatus(ChessBoardEngine.applyMoveUnchecked(canDraw, drawMove), emptyList()).termination)
    }

    @Test fun crazyhouseDoesNotApplyFiftyMoveRule() {
        val crazy = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3[] w - - 100 51", ChessVariant.CRAZYHOUSE)
        assertEquals(GameTermination.ONGOING, ChessBoardEngine.evaluateGameStatus(crazy, emptyList()).termination)
        val standard = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 100 51")
        assertEquals(GameTermination.FIFTY_MOVE_RULE, ChessBoardEngine.evaluateGameStatus(standard, emptyList()).termination)
    }
}
