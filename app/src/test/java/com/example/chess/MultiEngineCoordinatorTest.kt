package com.example.chess

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiEngineCoordinatorTest {

    @Test fun incompleteRestrictedSearchIsExplicitAndNeverAFinalScore() {
        val pos = ChessBoardEngine.initialPosition()
        val failure = incompleteRestrictedSearch(pos, "Stockfish")
        assertFalse(failure.isFinal)
        assertNotNull(failure.failureReason)
        assertTrue(failure.evaluation.pvLines.isEmpty())
        assertEquals(pos.toFen(), failure.evaluation.fen)
    }

    @Test fun localSearchHonorsRootRestrictionsWithoutRestrictingReplies() = kotlinx.coroutines.runBlocking {
        val coordinator = MultiEngineCoordinator()
        try {
            val pos = ChessBoardEngine.initialPosition()
            val profile = EngineProfile("local", "Local", EngineKind.WASM_FALLBACK, depth = 2, searchMoves = listOf("a2a3"))
            val pv = coordinator.evaluatePosition(pos, listOf(profile)).pvLines.single()
            assertEquals("a2a3", pv.movesUci.first())
            assertTrue(pv.movesUci.size > 1)
            val invalid = coordinator.evaluatePosition(pos, listOf(profile.copy(searchMoves = listOf("a2a5"))))
            assertTrue(invalid.pvLines.isEmpty())
            assertEquals(0, invalid.depth)
        } finally { coordinator.close() }
    }

    @Test fun fusionWithoutAndroidContextNeverFallsBackToRawStockfish() = kotlinx.coroutines.runBlocking {
        val coordinator = MultiEngineCoordinator()
        try {
            val position = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
            val result = coordinator.evaluatePositionStream(position, emptyList(),
                fusionStockfish = FusionAlphaOptions()).toList().last()
            assertTrue(result.isFinal)
            assertTrue(result.evaluation.pvLines.isEmpty())
            assertEquals(listOf("Fusion α unavailable"), result.evaluation.activeEngineNames)
        } finally { coordinator.close() }
    }

    @Test
    fun humanPredictionIsOptInAndLegalOnOpponentsTurn() = kotlinx.coroutines.runBlocking {
        val coordinator = MultiEngineCoordinator()
        try {
            val pos = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
            val local = EngineProfile(id = "local", name = "local", kind = EngineKind.WASM_FALLBACK, depth = 1, multiPv = 2, moveTimeMs = 150)
            val human = EngineProfile(id = "human", name = "human", kind = EngineKind.MAIA_HUMAN)
            val withoutHuman = coordinator.evaluatePositionStream(pos, listOf(local), perspective = PieceColor.BLACK).toList().last()
            assertTrue(withoutHuman.isFinal)
            assertTrue(withoutHuman.evaluation.pvLines.isNotEmpty())
            assertEquals(null, withoutHuman.evaluation.maiaPredictionUci)
            val withHuman = coordinator.evaluatePositionStream(pos, listOf(local, human), perspective = PieceColor.BLACK).toList().last()
            assertTrue(withHuman.isFinal)
            assertTrue(ChessBoardEngine.generateLegalMoves(pos).any { it.uci == withHuman.evaluation.maiaPredictionUci })
            val noProfiles = coordinator.evaluatePositionStream(pos, emptyList()).toList().last()
            assertEquals(listOf("Local Kotlin search"), noProfiles.evaluation.activeEngineNames)
        } finally {
            coordinator.close()
        }
    }

    @Test
    fun uciMateSignIsFlippedWhenBlackToMoveAndFullSanBuilt() {
        // Fool's mate setup: Black to move with Qh4#
        val pos = ChessBoardEngine.fromFen("rnbqkbnr/pppp1ppp/8/4p3/6P1/5P2/PPPPP2P/RNBQKBNR b KQkq - 0 2")
        val infoLine = "info depth 14 multipv 1 score mate 1 nodes 42100 pv d8h4"
        val parsed = PersistentUciWsClient.parseUciInfoLine(infoLine, pos, "External Stockfish (WS)")

        assertNotNull(parsed)
        assertEquals(1, parsed!!.rank)
        assertEquals(14, parsed.depth)
        assertEquals(42100L, parsed.nodes)
        assertEquals(-1, parsed.pvLine.mateIn)
        assertTrue("Black mate score must be strongly negative in White perspective", parsed.pvLine.scoreCp < -25000)
        assertEquals(listOf("d8h4"), parsed.pvLine.movesUci)
        assertEquals(listOf("Qh4#"), parsed.pvLine.movesSan)
    }

    @Test
    fun uciMultiMovePvGeneratesCompleteSanContinuation() {
        val pos = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val infoLine = "info depth 16 multipv 1 score cp 35 nodes 120000 pv e2e4 e7e5 g1f3 b8c6"
        val parsed = PersistentUciWsClient.parseUciInfoLine(infoLine, pos, "External Stockfish (WS)")

        assertNotNull(parsed)
        assertEquals(35, parsed!!.pvLine.scoreCp)
        assertEquals(listOf("e2e4", "e7e5", "g1f3", "b8c6"), parsed.pvLine.movesUci)
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6"), parsed.pvLine.movesSan)
        assertEquals(4, parsed.pvLine.pvSpoken.size)
    }

    @Test
    fun ttMateScorePlyNormalizationPreservesRelativeDistance() {
        // Mate in 3 plies from current node stored at ply 2 => root score = 29000 - (2 + 3) = 28995
        val rootScoreAtPly2 = MultiEngineCoordinator.MATE_SCORE - 5
        val stored = MultiEngineCoordinator.toTtScore(rootScoreAtPly2, ply = 2)
        // Stored value should represent node-relative mate: 29000 - 3 = 28997
        assertEquals(MultiEngineCoordinator.MATE_SCORE - 3, stored)

        // When probed at ply 4, root score should be 29000 - (4 + 3) = 28993
        val probedAtPly4 = MultiEngineCoordinator.fromTtScore(stored, ply = 4)
        assertEquals(MultiEngineCoordinator.MATE_SCORE - 7, probedAtPly4)

        // Losing mate symmetry
        val losingAtPly2 = -MultiEngineCoordinator.MATE_SCORE + 5
        val storedLoss = MultiEngineCoordinator.toTtScore(losingAtPly2, ply = 2)
        assertEquals(-MultiEngineCoordinator.MATE_SCORE + 3, storedLoss)
        assertEquals(-MultiEngineCoordinator.MATE_SCORE + 7, MultiEngineCoordinator.fromTtScore(storedLoss, ply = 4))
    }

    @Test
    fun zobristHashDifferentiatesThreeCheckAndCrazyhouseState() {
        val coordinator = MultiEngineCoordinator()
        val base3Check = ChessBoardEngine.initialPosition(ChessVariant.THREE_CHECK)
        val withChecks = base3Check.copy(whiteChecksGiven = 2)
        assertNotEquals(
            "Three-Check positions with different check counts must not collide in TT",
            coordinator.computeZobristHash(base3Check),
            coordinator.computeZobristHash(withChecks)
        )

        val baseCh = ChessBoardEngine.initialPosition(ChessVariant.CRAZYHOUSE)
        val withPocket = baseCh.copy(whitePocket = listOf(PieceType.KNIGHT))
        assertNotEquals(
            "Crazyhouse positions with different pockets must not collide in TT",
            coordinator.computeZobristHash(baseCh),
            coordinator.computeZobristHash(withPocket)
        )
    }

    @Test
    fun passedPawnDetectionHandlesDoubledOpponentPawnsAccurately() {
        val coordinator = MultiEngineCoordinator()
        // White pawn on d4 (file 3, rank 3); Black has doubled pawns on d2 (rank 1, behind) AND d5 (rank 4, blocking)
        val blockedPos = ChessBoardEngine.fromFen("4k3/8/8/3p4/3P4/8/3p4/4K3 w - - 0 1")
        val wMask = IntArray(8)
        val bMask = IntArray(8)
        for (idx in 0 until 64) {
            val p = blockedPos.board[idx] ?: continue
            if (p.type == PieceType.PAWN) {
                val f = idx % 8
                val r = idx / 8
                if (p.color == PieceColor.WHITE) wMask[f] = wMask[f] or (1 shl r)
                else bMask[f] = bMask[f] or (1 shl r)
            }
        }
        assertFalse(
            "d4 pawn is blocked by d5 even though Black also has a pawn behind on d2",
            coordinator.isPassedPawn(blockedPos, Square(3, 3), PieceColor.WHITE, wMask, bMask)
        )

        // Remove the d5 blocker -> only d2 (behind) remains, so d4 IS passed
        val passedPos = ChessBoardEngine.fromFen("4k3/8/8/8/3P4/8/3p4/4K3 w - - 0 1")
        val bMaskClear = IntArray(8).also { it[3] = 1 shl 1 }
        assertTrue(
            "d4 pawn should be passed when enemy pawn on d-file is strictly behind it",
            coordinator.isPassedPawn(passedPos, Square(3, 3), PieceColor.WHITE, wMask, bMaskClear)
        )
    }

    @Test
    fun streamingEvaluationEmitsProgressiveDepthsAndFinalResult() = runTest {
        val coordinator = MultiEngineCoordinator()
        val pos = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        val profiles = listOf(
            EngineProfile(
                id = "sf_local",
                name = "Stockfish-UCI (Local)",
                kind = EngineKind.NATIVE_STOCKFISH_UCI,
                enabled = true,
                multiPv = 2,
                depth = 3,
                moveTimeMs = 1500
            )
        )

        val updates = coordinator.evaluatePositionStream(pos = pos, profiles = profiles).toList()
        assertTrue("Expected at least 2 progressive updates (depth 1 + deeper final)", updates.size >= 2)
        assertTrue("Final emission must be flagged isFinal=true", updates.last().isFinal)
        assertTrue("Depth should be monotonically non-decreasing", updates.last().evaluation.depth >= updates.first().evaluation.depth)
        assertTrue("MultiPV lines should be populated", updates.last().evaluation.pvLines.isNotEmpty())
        coordinator.close()
    }

    @Test
    fun repetitionAwareSearchAvoidsRepeatingWhenWinning() = runTest {
        val coordinator = MultiEngineCoordinator()
        // White has King + Queen vs lone Black King: repeating a move in history should be avoided
        val pos = ChessBoardEngine.fromFen("7k/5Q2/6K1/8/8/8/8/8 w - - 0 1")
        val repeatMove = ChessMove(Square.fromAlgebraic("f7")!!, Square.fromAlgebraic("f6")!!)
        val repeatedPos = ChessBoardEngine.applyMoveUnchecked(pos, repeatMove)

        val profiles = listOf(
            EngineProfile(
                id = "sf_local",
                name = "Stockfish-UCI (Local)",
                kind = EngineKind.FAIRY_VARIANT,
                enabled = true,
                multiPv = 1,
                depth = 2,
                moveTimeMs = 1000
            )
        )
        val eval = coordinator.evaluatePosition(
            pos = pos,
            profiles = profiles,
            positionHistory = listOf(repeatedPos, repeatedPos)
        )
        val bestUci = eval.pvLines.firstOrNull()?.movesUci?.firstOrNull()
        assertNotNull(bestUci)
        assertNotEquals("Winning side should avoid a repetition draw move", "f7f6", bestUci)
        assertTrue("Winning position should evaluate strongly positive for White", eval.scoreCpWhite > 500)
        coordinator.close()
    }
    @Test
    fun variantOptionsResetWhenReturningToStandardOr960() {
        assertEquals(
            listOf("setoption name UCI_Variant value chess", "setoption name UCI_Chess960 value false"),
            PersistentUciWsClient.variantOptionCommands(ChessVariant.STANDARD, ChessVariant.ATOMIC)
        )
        assertEquals(
            listOf("setoption name UCI_Chess960 value false"),
            PersistentUciWsClient.variantOptionCommands(ChessVariant.STANDARD, ChessVariant.CHESS960)
        )
        assertEquals(
            listOf("setoption name UCI_Variant value chess", "setoption name UCI_Chess960 value true"),
            PersistentUciWsClient.variantOptionCommands(ChessVariant.CHESS960, ChessVariant.CRAZYHOUSE)
        )
    }

    @Test
    fun removedCustomOptionsForceFreshUciSession() {
        assertTrue(PersistentUciWsClient.requiresOptionReset(setOf("Contempt", "Style"), setOf("Style")))
        assertFalse(PersistentUciWsClient.requiresOptionReset(setOf("Style"), setOf("style", "Contempt")))
        assertFalse(PersistentUciWsClient.requiresOptionReset(emptySet(), setOf("Style")))
    }

    @Test
    fun contemptIsResetWhenReturningToZero() {
        assertEquals("setoption name Contempt value 0", PersistentUciWsClient.contemptOptionCommand(0, 35))
        assertEquals("setoption name Contempt value -100", PersistentUciWsClient.contemptOptionCommand(-150, 0))
        assertEquals(null, PersistentUciWsClient.contemptOptionCommand(0, 0))
    }

}
