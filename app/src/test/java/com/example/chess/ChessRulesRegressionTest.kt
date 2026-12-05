package com.example.chess

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ChessRulesRegressionTest {
    @Test fun chess960RightsFollowTheOriginalRooks() {
        val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/2K2R2 w K - 0 1", ChessVariant.CHESS960)
        assertEquals("F", pos.castlingRights)
        val castle = ChessBoardEngine.generateLegalMoves(pos).first { it.isCastle }
        assertEquals("c1f1", castle.uci)
        assertEquals(PieceType.KING, ChessBoardEngine.applyMove(pos, castle)!!.pieceAt(6, 0)?.type)
        val rookMove = ChessBoardEngine.generateLegalMoves(pos).first { it.uci == "f1f2" }
        assertEquals("", ChessBoardEngine.applyMoveUnchecked(pos, rookMove).castlingRights)
    }

    @Test fun variantFenRoundTripsCheckCountsPocketsAndPromotions() {
        val three = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 1+2 0 1", ChessVariant.THREE_CHECK)
        assertEquals(2, three.whiteChecksGiven)
        assertEquals(1, three.blackChecksGiven)
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 1+2 0 1", three.toFen())

        val crazy = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/4q~3/4K3[PNp] w - - 0 1", ChessVariant.CRAZYHOUSE)
        assertEquals("4k3/8/8/8/8/8/4q~3/4K3[PNp] w - - 0 1", crazy.toFen())
        val capture = ChessBoardEngine.generateLegalMoves(crazy).first { it.uci == "e1e2" }
        val after = ChessBoardEngine.applyMoveUnchecked(crazy, capture)
        assertEquals(2, after.whitePocket.count { it == PieceType.PAWN })
    }

    @Test fun uciHistoryUsesOnlyAContiguousLegalSuffix() {
        val start = ChessBoardEngine.initialPosition()
        val first = ChessBoardEngine.generateLegalMoves(start).first { it.uci == "e2e4" }
        val mid = ChessBoardEngine.applyMoveUnchecked(start, first)
        val second = ChessBoardEngine.generateLegalMoves(mid).first { it.uci == "e7e5" }
        val current = ChessBoardEngine.applyMoveUnchecked(mid, second)
        assertEquals(listOf("e2e4", "e7e5"), UciPositionHistory.from(current, listOf(start, mid)).moves)
        assertEquals(listOf("e7e5"), UciPositionHistory.from(current, listOf(mid, mid)).moves)
    }

    @Test fun repetitionHashIgnoresNonCapturableEnPassant() {
        val coordinator = MultiEngineCoordinator()
        val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1")
        assertEquals(coordinator.repetitionHash(pos), coordinator.repetitionHash(pos.copy(enPassantSquare = Square(0, 5))))
    }

    @Test fun threefoldRequiresTwoPreviousOccurrences() {
        val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/R3K3 w - - 0 1")
        assertEquals(GameTermination.ONGOING, ChessBoardEngine.evaluateGameStatus(pos, listOf(pos)).termination)
        assertEquals(GameTermination.THREEFOLD_REPETITION, ChessBoardEngine.evaluateGameStatus(pos, listOf(pos, pos)).termination)
    }

    @Test fun incompleteVariantImportsAreMarkedUnfitForExternalEngine() {
        val fen = "4k3/8/8/8/8/8/8/4K3 w - - 0 1"
        assertTrue(!ChessBoardEngine.fromFen(fen, ChessVariant.CRAZYHOUSE).externalStateComplete)
        assertTrue(!ChessBoardEngine.fromFen(fen, ChessVariant.THREE_CHECK).externalStateComplete)
        assertTrue(ChessBoardEngine.initialPosition(ChessVariant.CRAZYHOUSE).externalStateComplete)
        assertTrue(ChessBoardEngine.initialPosition(ChessVariant.THREE_CHECK).externalStateComplete)
    }

    @Test fun fallbackKeepsEngineLabelHonest() = runTest {
        val pos = ChessBoardEngine.fromFen("7k/5Q2/6K1/8/8/8/8/8 w - - 0 1")
        val profile = EngineProfile("local", "Fairy Stockfish", EngineKind.FAIRY_VARIANT, multiPv = 1, depth = 2, moveTimeMs = 1000)
        val eval = MultiEngineCoordinator().evaluatePosition(pos, listOf(profile))
        assertEquals(listOf("Local Kotlin search"), eval.activeEngineNames)
        assertTrue(eval.pvLines.isNotEmpty())
    }
}
