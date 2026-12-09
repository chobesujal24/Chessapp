package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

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

    @Test
    fun searchTimeoutTracksMovetimeAndKeepsDepthOnlyHeadroom() {
        // Short live movetime no longer waits behind a fixed 40 s floor.
        assertEquals(10_000L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 2_000, depth = 0, searchNodes = 0L))
        assertEquals(8_450L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 450, depth = 4, searchNodes = 0L))
        // Game Review Deep preset (15 s) and anything above goCommand's 15 s clamp.
        assertEquals(23_000L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 15_000, depth = 0, searchNodes = 0L))
        assertEquals(23_000L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 60_000, depth = 24, searchNodes = 0L))
        // Depth- or node-only presets (Game Review Depth 12-24) keep generous, scaled headroom.
        assertEquals(90_000L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 0, depth = 12, searchNodes = 0L))
        assertEquals(180_000L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 0, depth = 24, searchNodes = 0L))
        assertEquals(
            NativeStockfishClient.MIN_UNTIMED_SEARCH_TIMEOUT_MS,
            NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 0, depth = 4, searchNodes = 0L)
        )
        // Node-capped searches.
        assertEquals(
            NativeStockfishClient.MIN_UNTIMED_SEARCH_TIMEOUT_MS,
            NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 0, depth = 0, searchNodes = 2_000_000L)
        )
        assertEquals(
            NativeStockfishClient.MAX_UNTIMED_SEARCH_TIMEOUT_MS,
            NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 0, depth = 0, searchNodes = 50_000_000L)
        )
        // A movetime still bounds a node-capped search.
        assertEquals(10_000L, NativeStockfishClient.computeSearchTimeoutMs(moveTimeMs = 2_000, depth = 0, searchNodes = 50_000_000L))
        assertTrue(NativeStockfishClient.computeSearchTimeoutMs(0, 0, 0L) >= NativeStockfishClient.SEARCH_TIMEOUT_MARGIN_MS)
    }

    @Test
    fun cancellationSwitchesPollToShortDrainDeadline() {
        val start = 1_000_000_000L
        val searchDeadline = start + TimeUnit.MILLISECONDS.toNanos(180_000)
        assertEquals(searchDeadline, NativeStockfishClient.pollDeadlineNanos(searchDeadline, cancelledAtNanos = null))
        val cancelledAt = start + TimeUnit.MILLISECONDS.toNanos(300)
        val drain = NativeStockfishClient.pollDeadlineNanos(searchDeadline, cancelledAt)
        assertEquals(cancelledAt + TimeUnit.MILLISECONDS.toNanos(NativeStockfishClient.CANCEL_DRAIN_MS), drain)
        // Never extends past the original search deadline.
        val late = searchDeadline - TimeUnit.MILLISECONDS.toNanos(100)
        assertEquals(searchDeadline, NativeStockfishClient.pollDeadlineNanos(searchDeadline, late))
        assertEquals(0L, NativeStockfishClient.remainingMillis(drain, drain + 1))
        assertEquals(2_500L, NativeStockfishClient.remainingMillis(drain, cancelledAt))
    }

    @Test
    fun drainingStaleLinesPreservesEngineExitMarker() {
        val queue = LinkedBlockingQueue(listOf("info depth 12 score cp 30 pv e2e4", "bestmove e2e4"))
        assertFalse(NativeStockfishClient.drainStaleLines(queue))
        assertTrue(queue.isEmpty())

        queue.addAll(listOf("info depth 3 pv d2d4", NativeStockfishClient.ENGINE_EOF, "bestmove d2d4"))
        assertTrue(NativeStockfishClient.drainStaleLines(queue))
        assertEquals(listOf(NativeStockfishClient.ENGINE_EOF), queue.toList())
    }

    @Test
    fun searchStateRejectsStaleAndCancelledLines() {
        val state = UciSearchState()
        assertFalse(state.awaitingBestMove)
        state.begin(1L)
        assertTrue(state.awaitingBestMove)
        assertTrue(state.accepts(1L, cancelled = false))
        assertFalse(state.accepts(1L, cancelled = true))
        assertFalse(state.accepts(2L, cancelled = false))

        // A cancelled search whose bestmove never arrived must be resynchronized first.
        state.resynced()
        assertFalse(state.awaitingBestMove)
        state.begin(2L)
        assertFalse("stale search must not confirm the newer one", state.confirmBestMove(1L))
        assertTrue(state.awaitingBestMove)
        assertTrue(state.confirmBestMove(2L))
        assertFalse(state.awaitingBestMove)
        assertFalse(state.accepts(2L, cancelled = false))
    }

    @Test
    fun shutdownJoinSharesOneDeadline() {
        val blockers = List(2) {
            Thread { runCatching { Thread.sleep(10_000) } }.apply { isDaemon = true; start() }
        }
        try {
            val started = System.nanoTime()
            assertFalse(NativeStockfishClient.joinAllWithin(blockers, 1_000L))
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            // Two sequential joins would take ~2 s; one shared deadline stays near 1 s.
            assertTrue("joins must not add up (took ${elapsedMs} ms)", elapsedMs < 1_800L)
        } finally {
            blockers.forEach { it.interrupt() }
        }
        val finished = Thread {}.apply { start(); join() }
        assertTrue(NativeStockfishClient.joinAllWithin(listOf(finished, null), 300L))
    }

    @Test
    fun barSearchIsSharedOnlyWhenMainSearchIsFullStrengthStockfishFull() {
        val full = EngineProfile(
            StockfishProfiles.FULL_ID, StockfishProfiles.FULL_NAME, EngineKind.NATIVE_STOCKFISH_UCI,
            depth = 0, moveTimeMs = 2_000
        )
        val lite = EngineProfile(StockfishProfiles.LITE_ID, StockfishProfiles.LITE_NAME, EngineKind.NATIVE_STOCKFISH_UCI)
        val ws = EngineProfile("ws", "WS", EngineKind.EXTERNAL_WS, wsUrl = "ws://localhost:8080")
        val cloud = EngineProfile("cloud", "Cloud", EngineKind.LICHESS_CLOUD)
        val maia = EngineProfile("maia", "Maia", EngineKind.MAIA_HUMAN)
        fun shares(
            profiles: List<EngineProfile>,
            variant: ChessVariant = ChessVariant.STANDARD,
            maiaPrimary: Boolean = false,
            maiaEvalBar: Boolean = false,
            maiaFusion: Boolean = false
        ) = NativeStockfishClient.mainSearchProvidesFullBar(profiles, variant, maiaPrimary, maiaEvalBar, maiaFusion)

        assertTrue(shares(listOf(full, lite)))
        assertTrue(shares(listOf(maia, full)))
        assertTrue(shares(listOf(lite.copy(enabled = false), full), ChessVariant.CHESS960))

        assertFalse("Lite-only keeps the independent Full bar", shares(listOf(lite, full.copy(enabled = false))))
        assertFalse("Lite first resolves to Lite", shares(listOf(lite, full)))
        assertFalse(shares(listOf(ws, full)))
        assertFalse("Lichess cloud first", shares(listOf(cloud, full)))
        assertFalse(shares(listOf(full, cloud)))
        assertFalse(shares(listOf(full), maiaPrimary = true))
        assertFalse(shares(listOf(full), maiaEvalBar = true))
        assertFalse(shares(listOf(full), maiaFusion = true))
        assertFalse(shares(listOf(full.copy(limitStrength = true))))
        assertFalse(shares(listOf(full.copy(skillLevel = 10))))
        assertFalse(shares(listOf(full), ChessVariant.CRAZYHOUSE))
        // Sharing must not weaken the bar below the independent 2 s / uncapped profile.
        assertFalse("default depth-12 Full keeps the deeper bar", shares(listOf(full.copy(depth = 12))))
        assertFalse(shares(listOf(full.copy(moveTimeMs = 1_500))))
        assertFalse(shares(listOf(full.copy(searchNodes = 1_000_000L))))
        assertTrue(shares(listOf(full.copy(depth = 20, moveTimeMs = 2_500))))
        assertTrue("strong analysis preset", shares(listOf(full.copy(depth = 30, multiPv = 1, moveTimeMs = 15_000))))
        assertFalse(shares(emptyList()))
    }

    @Test
    fun onlyScoredFullSnapshotsMirrorIntoBar() {
        val fen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        fun eval(depth: Int, names: List<String>) = EngineEvaluation(
            fen = fen, variant = ChessVariant.STANDARD, depth = depth, nodesEvaluated = 1L,
            scoreCpWhite = 20, activeEngineNames = names
        )
        assertTrue(NativeStockfishClient.isFullBarSnapshot(eval(12, listOf(StockfishProfiles.FULL_NAME))))
        assertFalse(NativeStockfishClient.isFullBarSnapshot(eval(0, listOf(StockfishProfiles.FULL_NAME))))
        assertFalse(NativeStockfishClient.isFullBarSnapshot(eval(12, listOf(StockfishProfiles.LITE_NAME))))
        assertFalse(NativeStockfishClient.isFullBarSnapshot(eval(12, listOf("Local Kotlin search"))))
    }
}
