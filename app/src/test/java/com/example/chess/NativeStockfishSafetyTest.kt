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

    @Test
    fun clampsNativeThreadsAndHashForRuntimeBitness() {
        assertEquals(4, NativeStockfishClient.clampThreadsForRuntime(8, is64Bit = true))
        assertEquals(1, NativeStockfishClient.clampThreadsForRuntime(0, is64Bit = true))
        assertEquals(2, NativeStockfishClient.clampThreadsForRuntime(8, is64Bit = false))

        assertEquals(128, NativeStockfishClient.clampHashMbForRuntime(256, is64Bit = true))
        assertEquals(8, NativeStockfishClient.clampHashMbForRuntime(2, is64Bit = true))
        assertEquals(32, NativeStockfishClient.clampHashMbForRuntime(128, is64Bit = false))
    }

    @Test
    fun interactiveSessionBudgetAlignsBarMainAndBotWithoutThrashing() {
        val flagshipFull = EngineProfile(
            id = StockfishProfiles.FULL_ID,
            name = StockfishProfiles.FULL_NAME,
            kind = EngineKind.NATIVE_STOCKFISH_UCI,
            enabled = true,
            threads = 8,
            hashMb = 256
        )
        // Live Arena / Studio Bot Play cap to <=2t / <=64 MB on 64-bit to share RAM with WebViews.
        assertEquals(
            2 to 64,
            NativeStockfishClient.interactiveSessionBudget(
                profiles = listOf(flagshipFull),
                budgetThreads = 8,
                budgetHashMb = 256,
                conserveMemory = true,
                is64Bit = true
            )
        )
        // Offline Studio Analyze caps to <=4t / <=128 MB on 64-bit.
        assertEquals(
            4 to 128,
            NativeStockfishClient.interactiveSessionBudget(
                profiles = listOf(flagshipFull),
                budgetThreads = 8,
                budgetHashMb = 256,
                conserveMemory = false,
                is64Bit = true
            )
        )
        // Low-RAM 32-bit device never defaults upward to 2t/64 MB.
        assertEquals(
            1 to 32,
            NativeStockfishClient.interactiveSessionBudget(
                profiles = listOf(flagshipFull),
                budgetThreads = 1,
                budgetHashMb = 32,
                conserveMemory = true,
                is64Bit = false
            )
        )
        // User-lowered custom profile is respected so bar and main search stay aligned.
        val customLow = flagshipFull.copy(threads = 1, hashMb = 24)
        assertEquals(
            1 to 24,
            NativeStockfishClient.interactiveSessionBudget(
                profiles = listOf(customLow),
                budgetThreads = 7,
                budgetHashMb = 128,
                conserveMemory = true,
                is64Bit = true
            )
        )
    }

    @Test
    fun prefersLiteOnlyMatchesWhenOnlyLiteIsEnabled() {
        val full = EngineProfile(
            id = StockfishProfiles.FULL_ID,
            name = StockfishProfiles.FULL_NAME,
            kind = EngineKind.NATIVE_STOCKFISH_UCI,
            enabled = false
        )
        val lite = EngineProfile(
            id = StockfishProfiles.LITE_ID,
            name = StockfishProfiles.LITE_NAME,
            kind = EngineKind.NATIVE_STOCKFISH_UCI,
            enabled = true
        )
        assertTrue(NativeStockfishClient.prefersLiteOnly(listOf(full, lite)))
        assertFalse(NativeStockfishClient.prefersLiteOnly(listOf(full.copy(enabled = true), lite)))
        assertFalse(NativeStockfishClient.prefersLiteOnly(listOf(full, lite.copy(enabled = false))))
    }
}
