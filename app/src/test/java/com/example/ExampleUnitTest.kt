package com.example

import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.EngineKind
import com.example.chess.EngineProfile
import com.example.chess.GameTermination
import com.example.chess.MultiEngineCoordinator
import com.example.chess.OpeningExplorer
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.Square
import com.example.data.LlmAdvancedConfig
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun chess960_castlingUsesOriginalRookFileAndMovesKingAndRookCorrectly() {
        // White King on c1 (file 2), White Rook on f1 (file 5) for kingside castling
        val pos = ChessBoardEngine.fromFen(
            fen = "4k3/8/8/8/8/8/8/2K2R2 w K - 0 1",
            variant = ChessVariant.CHESS960
        )
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        val castleMove = legal.firstOrNull { it.isCastle && it.to == Square(6, 0) }
        assertNotNull("Expected Chess960 kingside castling move to g1", castleMove)
        assertEquals(5, castleMove!!.castleRookFromFile)

        val next = ChessBoardEngine.applyMove(pos, castleMove)
        assertNotNull(next)
        assertEquals(PieceType.KING, next!!.pieceAt(Square(6, 0))?.type)
        assertEquals(PieceType.ROOK, next.pieceAt(Square(5, 0))?.type)
        assertNull(next.pieceAt(Square(2, 0)))
    }

    @Test
    fun atomic_enPassantExplosionDestroysAdjacentNonPawnPieces() {
        // White pawn e5 captures black pawn d5 en passant on d6; black knight on c6 should explode, pawns survive
        val pos = ChessBoardEngine.fromFen(
            fen = "4k3/8/2n1p3/3pP3/8/8/8/4K3 w - d6 0 1",
            variant = ChessVariant.ATOMIC
        )
        val legal = ChessBoardEngine.generateLegalMoves(pos)
        val ep = legal.firstOrNull { it.isEnPassant && it.to == Square(3, 5) }
        assertNotNull("Expected legal en passant move exd6 in Atomic", ep)

        val next = ChessBoardEngine.applyMove(pos, ep!!)
        assertNotNull(next)
        // Both capturing pawn and captured pawn are gone
        assertNull(next!!.pieceAt(Square(3, 5)))
        assertNull(next.pieceAt(Square(3, 4)))
        assertNull(next.pieceAt(Square(4, 4)))
        // Adjacent black knight on c6 exploded
        assertNull(next.pieceAt(Square(2, 5)))
        // Adjacent black pawn on e6 survives Atomic explosions
        assertEquals(PieceType.PAWN, next.pieceAt(Square(4, 5))?.type)
    }

    @Test
    fun evaluateGameStatus_detectsFiftyMoveInsufficientStalemateCheckmateAndThreeCheck() {
        // 1. 50-move rule (halfMoveClock = 100)
        val fiftyPos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/4R3/4K3 w - - 100 60")
        val fiftyStatus = ChessBoardEngine.evaluateGameStatus(fiftyPos, listOf(fiftyPos))
        assertEquals(GameTermination.FIFTY_MOVE_RULE, fiftyStatus.termination)
        assertEquals("1/2-1/2", fiftyStatus.pgnResult)

        // 2. Insufficient material: K vs K and K+B vs K
        val kkPos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/4K3 w - - 0 1")
        assertEquals(
            GameTermination.INSUFFICIENT_MATERIAL,
            ChessBoardEngine.evaluateGameStatus(kkPos, listOf(kkPos)).termination
        )
        val kbkPos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/2B5/4K3 w - - 0 1")
        assertEquals(
            GameTermination.INSUFFICIENT_MATERIAL,
            ChessBoardEngine.evaluateGameStatus(kbkPos, listOf(kbkPos)).termination
        )

        // 3. Stalemate (Black to move on h8, White King f7, White Queen g6)
        val stalePos = ChessBoardEngine.fromFen("7k/5K2/6Q1/8/8/8/8/8 b - - 0 1")
        assertEquals(
            GameTermination.STALEMATE,
            ChessBoardEngine.evaluateGameStatus(stalePos, listOf(stalePos)).termination
        )

        // 4. Checkmate (Black to move on h8, White King f7, White Queen g7)
        val matePos = ChessBoardEngine.fromFen("7k/5KQ1/8/8/8/8/8/8 b - - 0 1")
        val mateStatus = ChessBoardEngine.evaluateGameStatus(matePos, listOf(matePos))
        assertEquals(GameTermination.CHECKMATE, mateStatus.termination)
        assertEquals(PieceColor.WHITE, mateStatus.winner)
        assertEquals("1-0", mateStatus.pgnResult)

        // 5. Three-Check win
        val threeCheckPos = ChessBoardEngine.fromFen(
            fen = "4k3/8/8/8/8/8/8/4K3 b - - 0 1",
            variant = ChessVariant.THREE_CHECK
        ).copy(whiteChecksGiven = 3)
        val threeCheckStatus = ChessBoardEngine.evaluateGameStatus(threeCheckPos, listOf(threeCheckPos))
        assertEquals(GameTermination.VARIANT_WIN, threeCheckStatus.termination)
        assertEquals(PieceColor.WHITE, threeCheckStatus.winner)
    }

    @Test
    fun multiEngineCoordinator_concurrentEvaluationsAndVariantStaticEval() = runBlocking {
        val coordinator = MultiEngineCoordinator()
        val profiles = listOf(
            EngineProfile(
                id = "test_sf",
                name = "Test Stockfish",
                kind = EngineKind.NATIVE_STOCKFISH_UCI,
                enabled = true,
                depth = 2,
                multiPv = 2,
                threads = 1,
                hashMb = 16,
                skillLevel = 20,
                uciElo = 2800
            )
        )
        val fens = listOf(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
            "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2",
            "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3"
        )
        val results = fens.map { fen ->
            async {
                val pos = ChessBoardEngine.fromFen(fen)
                coordinator.evaluatePosition(pos = pos, profiles = profiles)
            }
        }.awaitAll()

        results.forEachIndexed { idx, eval ->
            assertEquals(fens[idx], eval.fen)
            assertTrue("Expected non-empty PV lines", eval.pvLines.isNotEmpty())
        }

        // Antichess static eval favors the side with FEWER pieces
        val antiWhiteLess = ChessBoardEngine.fromFen(
            fen = "rnbqkbnr/pppppppp/8/8/8/8/8/4P3 w - - 0 1",
            variant = ChessVariant.ANTICHESS
        )
        assertTrue(
            "In Antichess having far fewer pieces should score positively for White",
            coordinator.staticEvaluate(antiWhiteLess) > 0
        )

        // Horde static eval works cleanly without a White king
        val hordeStart = ChessBoardEngine.initialPosition(ChessVariant.HORDE)
        val hordeEval = coordinator.staticEvaluate(hordeStart)
        assertFalse("Horde static eval should be finite and non-extreme", hordeEval > 10000 || hordeEval < -10000)
    }

    @Test
    fun openingExplorer_recognizesTranspositionsAndReturnsNullForNonStandardVariants() {
        // Transposition into Queen's Gambit Declined via different move orders:
        // 1. d4 d5 2. c4 e6 vs 1. c4 e6 2. d4 d5
        var pos1 = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        listOf("d2d4", "d7d5", "c2c4", "e7e6").forEach { uci ->
            val mv = ChessBoardEngine.generateLegalMoves(pos1).first { it.uci == uci }
            pos1 = ChessBoardEngine.applyMoveUnchecked(pos1, mv)
        }
        var pos2 = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        listOf("c2c4", "e7e6", "d2d4", "d7d5").forEach { uci ->
            val mv = ChessBoardEngine.generateLegalMoves(pos2).first { it.uci == uci }
            pos2 = ChessBoardEngine.applyMoveUnchecked(pos2, mv)
        }

        val rec1 = OpeningExplorer.recognize(listOf("d2d4", "d7d5", "c2c4", "e7e6"), pos1)
        val rec2 = OpeningExplorer.recognize(listOf("c2c4", "e7e6", "d2d4", "d7d5"), pos2)
        assertNotNull(rec1)
        assertNotNull(rec2)
        assertEquals(rec1!!.eco, rec2!!.eco)
        assertEquals(rec1.name, rec2.name)

        // Non-standard variant must return null
        val chess960Pos = ChessBoardEngine.initialPosition(ChessVariant.CHESS960)
        assertNull(OpeningExplorer.recognize(emptyList(), chess960Pos))
    }

    @Test
    fun llmAdvancedConfig_validatesThinkingLevelAndEstimatesRam() {
        // Flash-Lite supports MINIMAL
        val flashLiteMinimal = LlmAdvancedConfig(
            geminiModelId = "gemini-3.5-flash-lite",
            geminiThinkingLevel = "MINIMAL"
        )
        assertEquals("MINIMAL", flashLiteMinimal.validatedThinkingLevel())

        // Non-flash-lite clamps MINIMAL -> LOW
        val hydrogenMinimal = LlmAdvancedConfig(
            geminiModelId = "gemini-4-hydrogen",
            geminiThinkingLevel = "MINIMAL"
        )
        assertEquals("LOW", hydrogenMinimal.validatedThinkingLevel())

        // RAM estimation scales up with larger context size and F16 KV cache
        val smallRam = LlmAdvancedConfig(contextSize = 2048, kvCacheQuant = "Q4_0").estimatedRamMb()
        val largeRam = LlmAdvancedConfig(contextSize = 8192, kvCacheQuant = "F16").estimatedRamMb()
        assertTrue("Expected 8K F16 context RAM ($largeRam MB) > 2K Q4_0 RAM ($smallRam MB)", largeRam > smallRam)
    }

    @Test
    fun pgnParser_parsesChessComPgnWithClockCommentsAndCastling() {
        val chessComPgn = """
            [Event "Live Chess"]
            [Site "Chess.com"]
            [Date "2026.12.01"]
            [White "Hikaru"]
            [Black "MagnusCarlsen"]
            [Result "1-0"]
            [WhiteElo "3200"]
            [BlackElo "3220"]
            [TimeControl "180+2"]
            [ECO "C50"]

            1. e4 {[%clk 0:03:00]} 1... e5 {[%clk 0:03:00]} 2. Nf3 {[%clk 0:02:59]} 2... Nc6 {[%clk 0:02:58]}
            3. Bc4 {[%clk 0:02:57]} 3... Bc5 {[%clk 0:02:56]} 4. O-O {[%clk 0:02:55]} 4... Nf6 {[%clk 0:02:54]} 1-0
        """.trimIndent()

        val parsed = com.example.chess.PgnParser.parsePgn(chessComPgn)
        assertNotNull("Expected valid parsed Chess.com PGN", parsed)
        assertEquals("Hikaru", parsed!!.whiteName)
        assertEquals("MagnusCarlsen", parsed.blackName)
        assertEquals(3200, parsed.whiteElo)
        assertEquals("3+2", parsed.timeControl)
        assertEquals("1-0", parsed.result)
        assertEquals(8, parsed.plies.size)
        assertEquals(9, parsed.positions.size)
        assertEquals("O-O", parsed.plies[6].san)
    }

    @Test
    fun gameReviewAnalyzer_caps2AccuracyAnd10TierClassificationWorkEndToEnd() = runBlocking {
        // Logistic Win% curve is symmetric and monotonic
        assertEquals(50.0, com.example.chess.GameReviewAnalyzer.winProbabilityWhite(0), 0.1)
        assertTrue(com.example.chess.GameReviewAnalyzer.winProbabilityWhite(300) > 70.0)
        assertTrue(com.example.chess.GameReviewAnalyzer.winProbabilityWhite(-300) < 30.0)
        assertEquals(100.0, com.example.chess.GameReviewAnalyzer.winProbabilityWhite(0, mateIn = 2), 0.01)

        // Accuracy scales smoothly from 100% (best) down on big drops
        assertEquals(100.0, com.example.chess.GameReviewAnalyzer.moveAccuracyPercent(60.0, 60.0), 0.1)
        val blunderAcc = com.example.chess.GameReviewAnalyzer.moveAccuracyPercent(70.0, 30.0)
        assertTrue("Expected blunder move accuracy < 30%, was $blunderAcc", blunderAcc < 30.0)

        // All 10 Chess.com MoveQuality entries exist
        assertEquals(10, com.example.chess.MoveQuality.entries.size)

        // End-to-end mini game analysis (Scholar's mate blunder sequence)
        val game = com.example.chess.PgnParser.parseSanMoveList(
            movesSan = listOf("e4", "e5", "Qh5", "Nc6", "Bc4", "Nf6", "Qxf7#"),
            result = "1-0"
        )
        assertNotNull(game)
        // The production review requires native Stockfish; this JVM test exercises
        // the review pipeline with its explicitly injected local test evaluator.
        val coordinator = MultiEngineCoordinator()
        val result = com.example.chess.GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = game!!, sessionId = 1L, onProgress = {}
        ) { pos, history -> coordinator.evaluatePosition(pos, emptyList(), positionHistory = history) }
        assertFalse(result.isAnalyzing)
        assertEquals(7, result.reviewedMoves.size)
        assertTrue(result.whiteAccuracy in 20.0..100.0)
        assertTrue(result.blackAccuracy in 0.0..100.0)
        assertTrue(result.whiteEstimatedElo in 400..2900)
    }

    @Test
    fun gameReviewAnalyzer_expectedPointsLostThresholdsMatch10TierSpec() {
        val classify = com.example.chess.GameReviewAnalyzer::classifyPly

        // Book move
        assertEquals(
            com.example.chess.MoveQuality.BOOK,
            classify(true, false, false, 52.0, 50.0, 1.0, false, false, false)
        )
        // Brilliant: sound sacrifice with EPL <= 0.02 in non-trivial game
        assertEquals(
            com.example.chess.MoveQuality.BRILLIANT,
            classify(false, true, true, 58.0, 57.5, 5.0, false, false, false)
        )
        // Great: top engine move with >= 0.12 EP gap over 2nd best
        assertEquals(
            com.example.chess.MoveQuality.GREAT,
            classify(false, true, false, 60.0, 60.0, 15.0, false, false, false)
        )
        // Best: top engine move
        assertEquals(
            com.example.chess.MoveQuality.BEST,
            classify(false, true, false, 55.0, 55.0, 2.0, false, false, false)
        )
        // Excellent: 0.005 < EPL <= 0.02
        assertEquals(
            com.example.chess.MoveQuality.EXCELLENT,
            classify(false, false, false, 55.0, 53.5, 2.0, false, false, false)
        )
        // Good: 0.02 < EPL <= 0.05
        assertEquals(
            com.example.chess.MoveQuality.GOOD,
            classify(false, false, false, 55.0, 51.0, 2.0, false, false, false)
        )
        // Inaccuracy: 0.05 < EPL <= 0.10
        assertEquals(
            com.example.chess.MoveQuality.INACCURACY,
            classify(false, false, false, 60.0, 52.0, 2.0, false, false, false)
        )
        // Mistake: 0.10 < EPL <= 0.20
        assertEquals(
            com.example.chess.MoveQuality.MISTAKE,
            classify(false, false, false, 60.0, 45.0, 2.0, false, false, false)
        )
        // Miss: opponent just blundered and player failed to capitalize (>0.10 EPL) without losing
        assertEquals(
            com.example.chess.MoveQuality.MISS,
            classify(false, false, false, 72.0, 55.0, 2.0, true, false, false)
        )
        // Blunder: EPL > 0.20
        assertEquals(
            com.example.chess.MoveQuality.BLUNDER,
            classify(false, false, false, 65.0, 35.0, 2.0, false, false, false)
        )
        // Endgame backstop: already completely winning (>96% EP) is not escalated to Blunder
        assertEquals(
            com.example.chess.MoveQuality.GOOD,
            classify(false, false, false, 99.5, 96.5, 1.0, false, false, false)
        )

        // Figurine SAN + Unicode castling dash parsing
        val figurineGame = com.example.chess.PgnParser.parseSanMoveList(
            listOf("e4", "e5", "♘f3", "♘c6", "♗c4", "♗c5", "O–O")
        )
        assertNotNull("Expected figurine SAN & en-dash castling to parse cleanly", figurineGame)
        assertEquals(7, figurineGame!!.plies.size)
        assertEquals("O-O", figurineGame.plies.last().san)
    }
}
