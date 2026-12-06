package com.example.chess

import org.junit.Assert.assertNotNull
import org.junit.Test

class FenParserRobustnessTest {
    @Test fun overflowingRankWithPromotionMarkerDoesNotCrash() {
        assertNotNull(ChessBoardEngine.fromFen("9~/8/8/8/8/8/8/8 w - - 0 1", ChessVariant.CRAZYHOUSE))
        assertNotNull(ChessBoardEngine.fromFen("99~/8/8/8/8/8/8/8 w - - 0 1", ChessVariant.STANDARD))
    }
}
