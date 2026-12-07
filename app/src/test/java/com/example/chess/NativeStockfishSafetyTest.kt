package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeStockfishSafetyTest {

    @Test
    fun startPositionAndLegalCheckAreSafe() {
        val start = ChessBoardEngine.fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")
        assertTrue(FenValidation.isSafeForStockfish(start))

        // White king is in check and it IS White's turn to move.
        val legalCheck = ChessBoardEngine.fromFen("rnb1kbnr/pppp1ppp/8/4p3/5PPq/8/PPPPP2P/RNBQKBNR w KQkq - 1 3")
        assertTrue(FenValidation.isSafeForStockfish(legalCheck))
    }

    @Test
    fun rejectsCapturableOpponentKing() {
        // White queen on f7 gives check to Black king on e8, but FEN claims White to move
        // (Stockfish 19 Position::set() treats this as "Unsupported position. King can be captured.").
        val badTurn = ChessBoardEngine.fromFen("rnbqkbnr/pppppQpp/8/8/4P3/8/PPPP1PPP/RNB1KBNR w KQkq - 0 3")
        assertFalse(FenValidation.isSafeForStockfish(badTurn))
    }

    @Test
    fun reconcileObservedPositionAutoFlipsMisreadTurnOnCheck() {
        // Scraped board has Black king in check from White queen on f7, with wrong STM 'w' and stale EP square.
        val scraped = ChessBoardEngine.fromFen("rnbqkbnr/pppppQpp/8/8/4P3/8/PPPP1PPP/RNB1KBNR w KQkq e3 0 3")
        val reconciled = FenValidation.reconcileObservedPosition(scraped)
        assertNotNull(reconciled)
        assertEquals(PieceColor.BLACK, reconciled!!.sideToMove)
        assertNull(reconciled.enPassantSquare)
        assertTrue(FenValidation.isSafeForStockfish(reconciled))
    }

    @Test
    fun reconcileObservedPositionDropsDoubleCheckOfBothKings() {
        // Impossible animation frame: both kings simultaneously attacked.
        val bothInCheck = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/4R3/4K2r w - - 0 1")
        assertFalse(FenValidation.isSafeForStockfish(bothInCheck))
        assertNull(FenValidation.reconcileObservedPosition(bothInCheck))
    }

    @Test
    fun rejectsExcessPawnsAndImpossiblePromotionSurplus() {
        // 9 white pawns (e.g. duplicated dragged DOM clone)
        val ninePawns = ChessBoardEngine.fromFen("4k3/8/8/8/8/4P3/PPPPPPPP/4K3 w - - 0 1")
        assertFalse(FenValidation.isSafeForStockfish(ninePawns))
        assertNull(FenValidation.reconcileObservedPosition(ninePawns))

        // 8 white pawns + 2 white queens (surplus 1 > 8 - 8)
        val impossibleQueens = ChessBoardEngine.fromFen("4k3/8/8/8/8/2QQ4/PPPPPPPP/4K3 w - - 0 1")
        assertFalse(FenValidation.isSafeForStockfish(impossibleQueens))

        // 7 white pawns + 2 white queens (legal: 1 pawn promoted!)
        val legalPromotion = ChessBoardEngine.fromFen("4k3/8/8/8/8/2QQ4/PPPPPPP1/4K3 w - - 0 1")
        assertTrue(FenValidation.isSafeForStockfish(legalPromotion))
    }

    @Test
    fun rejectsNonStandardVariantsAndRankOneOrEightPawns() {
        val pawnOnEighth = ChessBoardEngine.fromFen("4k2P/8/8/8/8/8/8/4K3 w - - 0 1")
        assertFalse(FenValidation.isSafeForStockfish(pawnOnEighth))

        val crazyhouse = ChessBoardEngine.fromFen(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1",
            ChessVariant.CRAZYHOUSE
        )
        assertFalse(FenValidation.isSafeForStockfish(crazyhouse))
    }
}
