package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Behavioural coverage for countAttackers after its delta tables were hoisted to object-level
 * constants (allocation fix): results must be identical to the per-call arrays.
 */
class CountAttackersTest {
    private val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)

    private fun count(fen: String, square: String, by: PieceColor): Int {
        val pos = ChessBoardEngine.fromFen(fen, ChessVariant.STANDARD)
        val sq = Square.fromAlgebraic(square) ?: error("bad square $square")
        return ChessBoardEngine.countAttackers(pos, sq, by)
    }

    @Test fun initialPositionAttackers() {
        fun sq(s: String) = Square.fromAlgebraic(s) ?: error("bad square $s")
        // c3: b2 and d2 pawns both cover it, plus the b1 knight.
        assertEquals(3, ChessBoardEngine.countAttackers(start, sq("c3"), PieceColor.WHITE))
        // f3: e2 and g2 pawns both cover it, plus the g1 knight.
        assertEquals(3, ChessBoardEngine.countAttackers(start, sq("f3"), PieceColor.WHITE))
        // e4 is attacked by nobody at move 1.
        assertEquals(0, ChessBoardEngine.countAttackers(start, sq("e4"), PieceColor.WHITE))
        // a3: only b2 pawn + b1 knight (no second flank); Black attacks nothing there.
        assertEquals(2, ChessBoardEngine.countAttackers(start, sq("a3"), PieceColor.WHITE))
        assertEquals(0, ChessBoardEngine.countAttackers(start, sq("a3"), PieceColor.BLACK))
        // c6 mirror for Black: b7 and d7 pawns plus the b8 knight.
        assertEquals(3, ChessBoardEngine.countAttackers(start, sq("c6"), PieceColor.BLACK))
    }

    @Test fun slidingAttackersOnClearLines() {
        // White rook on a1 with a clear a-file.
        val rookFen = "4k3/8/8/8/8/8/8/R3K3 w - - 0 1"
        assertEquals(1, count(rookFen, "a5", PieceColor.WHITE))
        assertEquals(0, count(rookFen, "a5", PieceColor.BLACK))

        // White bishop on c1 with a clear c1-h6 diagonal.
        val bishopFen = "4k3/8/8/8/8/8/8/2B1K3 w - - 0 1"
        assertEquals(1, count(bishopFen, "h6", PieceColor.WHITE))
        assertEquals(1, count(bishopFen, "e3", PieceColor.WHITE))
        // King adjacency: e1 attacks f2 (and only the king does there).
        assertEquals(1, count(bishopFen, "f2", PieceColor.WHITE))
        assertEquals(0, count(bishopFen, "f2", PieceColor.BLACK))
    }
}
