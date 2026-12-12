package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Test

class VariantMaterialRegressionTest {
    private fun termination(fen: String, variant: ChessVariant) =
        ChessBoardEngine.evaluateGameStatus(ChessBoardEngine.fromFen(fen, variant), emptyList()).termination

    @Test fun atomicBareKingAndSingleRookCannotForceMate() {
        assertEquals(GameTermination.INSUFFICIENT_MATERIAL,
            termination("7k/8/8/8/8/8/8/K7 w - - 0 1", ChessVariant.ATOMIC))
        assertEquals(GameTermination.INSUFFICIENT_MATERIAL,
            termination("7k/8/8/8/8/8/8/KR6 w - - 0 1", ChessVariant.ATOMIC))
        assertEquals(GameTermination.ONGOING,
            termination("7k/8/8/8/8/8/8/KQ6 w - - 0 1", ChessVariant.ATOMIC))
    }

    @Test fun atomicOppositeColorBishopsCannotExplodeEachOther() {
        assertEquals(GameTermination.INSUFFICIENT_MATERIAL,
            termination("2b1k3/8/8/8/8/8/8/2B1K3 w - - 0 1", ChessVariant.ATOMIC))
        assertEquals(GameTermination.ONGOING,
            termination("1b2k3/8/8/8/8/8/8/2B1K3 w - - 0 1", ChessVariant.ATOMIC))
    }

    @Test fun antichessBishopComplexesAndTwoKnights() {
        assertEquals(GameTermination.INSUFFICIENT_MATERIAL,
            termination("2b5/8/8/8/8/8/8/2B5 w - - 0 1", ChessVariant.ANTICHESS))
        assertEquals(GameTermination.ONGOING,
            termination("1b6/8/8/8/8/8/8/2B5 w - - 0 1", ChessVariant.ANTICHESS))
        assertEquals(GameTermination.ONGOING,
            termination("1n6/8/8/8/8/8/8/1N6 w - - 0 1", ChessVariant.ANTICHESS))
        assertEquals(GameTermination.ONGOING,
            termination("1n6/8/8/8/8/8/8/1N6 b - - 0 1", ChessVariant.ANTICHESS))
    }
}
