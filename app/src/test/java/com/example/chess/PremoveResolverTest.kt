package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PremoveResolverTest {
    @Test fun premoveMustBeLegalInTheNewPosition() {
        val start = ChessBoardEngine.initialPosition()
        val legal = ChessBoardEngine.generateLegalMoves(start)
        assertEquals("e2e4", resolveQueuedPremove(ChessMove.fromUci("e2e4")!!, legal)?.uci)
        assertNull(resolveQueuedPremove(ChessMove.fromUci("e2e5")!!, legal))
        assertNull(resolveQueuedPremove(ChessMove.fromUci("e7e5")!!, legal))
    }

    @Test fun tappingAnotherOwnPieceChangesSelectionInsteadOfQueuing() {
        val pos = ChessBoardEngine.initialPosition()
        val e2 = Square.fromAlgebraic("e2")!!
        val d2 = Square.fromAlgebraic("d2")!!
        val e4 = Square.fromAlgebraic("e4")!!
        assertEquals(false, shouldQueuePremoveOnTap(pos, e2, d2, PieceColor.WHITE))
        assertEquals(false, shouldQueuePremoveOnTap(pos, e2, e2, PieceColor.WHITE))
        assertEquals(true, shouldQueuePremoveOnTap(pos, e2, e4, PieceColor.WHITE))
        assertEquals(false, shouldQueuePremoveOnTap(pos, e2, e4, PieceColor.BLACK))
    }

    @Test fun chess960CastleCanTargetTheRookSquare() {
        val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/2K2R2 w K - 0 1", ChessVariant.CHESS960)
        assertEquals(true, shouldQueuePremoveOnTap(pos, Square.fromAlgebraic("c1")!!, Square.fromAlgebraic("f1")!!, PieceColor.WHITE))
        val resolved = resolveQueuedPremove(ChessMove.fromUci("c1f1")!!, ChessBoardEngine.generateLegalMoves(pos))
        assertEquals(true, resolved?.isCastle)
        assertEquals("c1f1", resolved?.uci)
    }

    @Test fun defaultPromotionIsQueenButExplicitUnderpromotionIsPreserved() {
        val pos = ChessBoardEngine.fromFen("7k/P7/8/8/8/8/8/7K w - - 0 1")
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        assertEquals(PieceType.QUEEN, resolveQueuedPremove(ChessMove.fromUci("a7a8")!!, legal)?.promotion)
        assertEquals(PieceType.KNIGHT, resolveQueuedPremove(ChessMove.fromUci("a7a8n")!!, legal)?.promotion)
    }
}
