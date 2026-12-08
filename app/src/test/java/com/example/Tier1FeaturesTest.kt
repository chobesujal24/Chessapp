package com.example

import com.example.chess.BotTimeControl
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessMove
import com.example.chess.ChessPosition
import com.example.chess.ChessVariant
import com.example.chess.EngineEvaluation
import com.example.chess.FenValidation
import com.example.chess.FusionBlender
import com.example.chess.GameReviewAnalyzer
import com.example.chess.GameReviewSpeedPreset
import com.example.chess.MaiaMoveCandidate
import com.example.chess.MaiaMoveSampler
import com.example.chess.NeuralMaiaRole
import com.example.chess.PgnParser
import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.PvLine
import com.example.chess.Square
import com.example.chess.predictionArrows
import com.example.live.LichessPerfFilter
import com.example.live.LichessSyncClient
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class Tier1FeaturesTest {

    // ---- 1. Fusion Mode (Maia + Stockfish) ----

    @Test
    fun fusionBlenderPrefersHumanMoveWithinCpToleranceForWhite() {
        val sfLines = listOf(
            pvLine(rank = 1, uci = "d2d4", san = "d4", cpWhite = 35),
            pvLine(rank = 2, uci = "e2e4", san = "e4", cpWhite = 20), // loss 15cp <= 50cp
            pvLine(rank = 3, uci = "g2g4", san = "g4", cpWhite = -180) // loss 215cp > 50cp
        )
        val maia = listOf(
            MaiaMoveCandidate("g2g4", "g4", 0.55f), // unsafe human blunder -> must be rejected
            MaiaMoveCandidate("e2e4", "e4", 0.35f), // safe & popular -> promoted to #1
            MaiaMoveCandidate("d2d4", "d4", 0.10f)  // safe & less popular -> #2
        )

        val blended = FusionBlender.blend(
            sideToMove = PieceColor.WHITE,
            engineLines = sfLines,
            maiaCandidates = maia,
            maxCpLoss = 50,
            modelLabel = "Maia-3"
        )

        assertEquals(listOf("e2e4", "d2d4", "g2g4"), blended.map { it.movesUci.first() })
        assertEquals(1, blended[0].rank)
        assertTrue(blended[0].isFusionLine)
        assertEquals("35% · +0.20", blended[0].formattedScore)
        assertEquals("Fusion (Maia-3 + SF)", blended[0].sourceEngine)
        assertFalse(blended[2].isFusionLine)
    }

    @Test
    fun fusionBlenderHandlesBlackMoverPerspectiveAndMateSafety() {
        // Black is to move: more negative centipawns = better for Black.
        val sfLines = listOf(
            pvLine(rank = 1, uci = "c7c5", san = "c5", cpWhite = -40), // best for Black
            pvLine(rank = 2, uci = "e7e5", san = "e5", cpWhite = -10), // Black loses 30cp (safe)
            pvLine(rank = 3, uci = "f7f6", san = "f6", cpWhite = 120)  // Black loses 160cp (unsafe)
        )
        val maia = listOf(
            MaiaMoveCandidate("e7e5", "e5", 0.60f),
            MaiaMoveCandidate("c7c5", "c5", 0.30f),
            MaiaMoveCandidate("f7f6", "f6", 0.10f)
        )
        val blended = FusionBlender.blend(PieceColor.BLACK, sfLines, maia, maxCpLoss = 50)
        assertEquals("e7e5", blended.first().movesUci.first())
        assertTrue(blended.first().isFusionLine)

        // Forced mate for White must NOT be demoted in favor of a non-mating human move.
        val mateLines = listOf(
            pvLine(rank = 1, uci = "d1h5", san = "Qh5#", cpWhite = 10000, mateIn = 1),
            pvLine(rank = 2, uci = "e2e4", san = "e4", cpWhite = 600, mateIn = null)
        )
        val maiaMate = listOf(
            MaiaMoveCandidate("e2e4", "e4", 0.80f),
            MaiaMoveCandidate("d1h5", "Qh5#", 0.20f)
        )
        val mateBlended = FusionBlender.blend(PieceColor.WHITE, mateLines, maiaMate, maxCpLoss = 150)
        assertEquals("d1h5", mateBlended.first().movesUci.first())
        assertTrue(mateBlended.first().isFusionLine)
        assertFalse(mateBlended[1].isFusionLine)
    }

    @Test
    fun fusionEvaluationNotTreatedAsMaiaPrimaryAndSuppressesDuplicateArrow() {
        val fusionPv = pvLine(rank = 1, uci = "e2e4", san = "e4", cpWhite = 25).copy(
            policyProbability = 0.52f,
            isFusionLine = true
        )
        val matchingEval = EngineEvaluation(
            fen = ChessBoardEngine.STANDARD_START_FEN,
            variant = ChessVariant.STANDARD,
            depth = 18,
            nodesEvaluated = 10_000L,
            scoreCpWhite = 25,
            pvLines = listOf(fusionPv),
            maiaPredictionUci = "e2e4",
            maiaPredictionSan = "e4",
            maiaConfidence = 0.52f,
            maiaPredictsCurrent = true
        )
        assertTrue(matchingEval.isFusionBlended)
        assertFalse(matchingEval.isMaiaPrimary)

        val arrowsSame = predictionArrows(
            evaluation = matchingEval,
            showOpponent = false,
            showHuman = true
        )
        assertNull(arrowsSame.humanStyle)

        // When Maia's #1 move was rejected as unsafe by Fusion, keep the dashed indicator.
        val filteredEval = matchingEval.copy(maiaPredictionUci = "g2g4", maiaPredictionSan = "g4")
        val arrowsDiff = predictionArrows(
            evaluation = filteredEval,
            showOpponent = false,
            showHuman = true
        )
        assertNotNull(arrowsDiff.humanStyle)
    }

    // ---- 2. Neural Maia Offline Bot Sampler & Clocks ----

    @Test
    fun maiaMoveSamplerRespectsArgmaxTemperatureAndOpeningVariety() {
        val e4 = ChessMove(Square(4, 1), Square(4, 3))
        val d4 = ChessMove(Square(3, 1), Square(3, 3))
        val c4 = ChessMove(Square(2, 1), Square(2, 3))
        val candidates = listOf(
            e4 to 0.55f,
            d4 to 0.30f,
            c4 to 0.15f
        )
        // Low temperature past opening always returns top move
        repeat(20) { i ->
            val picked = MaiaMoveSampler.sample(
                candidates = candidates,
                temperature = 0.02f,
                topP = 0.9f,
                plyCount = 16,
                openingVariety = false,
                random = Random(i)
            )
            assertEquals("e2e4", picked?.uci)
        }
        // High temperature / opening variety produces diverse moves over seeded draws
        val distinct = (0 until 40).mapNotNull { seed ->
            MaiaMoveSampler.sample(
                candidates = candidates,
                temperature = 0.50f,
                topP = 0.95f,
                plyCount = 2,
                openingVariety = true,
                random = Random(seed)
            )?.uci
        }.toSet()
        assertTrue("Expected variety across opening draws, got $distinct", distinct.size >= 2)
    }

    @Test
    fun maiaHumanPauseAndClockFormatting() {
        assertEquals(120L, MaiaMoveSampler.computeHumanThinkDelayMs(plyCount = 20, topConfidence = 0.3f, enabled = false))
        val fastDelay = MaiaMoveSampler.computeHumanThinkDelayMs(plyCount = 2, topConfidence = 0.92f, enabled = true, random = Random(1))
        val slowDelay = MaiaMoveSampler.computeHumanThinkDelayMs(plyCount = 24, topConfidence = 0.28f, enabled = true, random = Random(1))
        assertTrue("Expected opening move ($fastDelay) faster than sharp middlegame ($slowDelay)", fastDelay < slowDelay)

        assertEquals("0:00.0", MaiaMoveSampler.formatClockMs(0L))
        assertEquals("0:00.0", MaiaMoveSampler.formatClockMs(-500L))
        assertEquals("0:09.4", MaiaMoveSampler.formatClockMs(9_420L))
        assertEquals("0:10", MaiaMoveSampler.formatClockMs(10_000L))
        assertEquals("3:05", MaiaMoveSampler.formatClockMs(185_000L))
        assertEquals("No clock", BotTimeControl.UNLIMITED.label)
        assertFalse(BotTimeControl.UNLIMITED.isTimed)
        assertTrue(BotTimeControl.BLITZ_3_2.isTimed)
    }

    // ---- 3. Lichess Public Sync Client ----

    @Test
    fun lichessUsernameValidationUrlAndNdjsonParsing() {
        assertTrue(LichessSyncClient.isValidUsername("DrNykterstein"))
        assertTrue(LichessSyncClient.isValidUsername("user_1-test"))
        assertFalse(LichessSyncClient.isValidUsername("a"))
        assertFalse(LichessSyncClient.isValidUsername("bad user!"))

        val allUrl = LichessSyncClient.buildExportUrl("Magnus", maxGames = 15, perfFilter = LichessPerfFilter.ALL)
        assertTrue(allUrl.contains("/api/games/user/Magnus?"))
        assertTrue(allUrl.contains("max=15"))
        assertFalse(allUrl.contains("perfType="))

        val blitzUrl = LichessSyncClient.buildExportUrl("Magnus", maxGames = 20, perfFilter = LichessPerfFilter.BLITZ)
        assertTrue(blitzUrl.contains("perfType=blitz"))

        val ndjson = """
            {"id":"abc12345","rated":true,"variant":"standard","speed":"blitz","status":"resign","winner":"white","lastMoveAt":1700005000000,"clock":{"initial":180,"increment":2},"players":{"white":{"user":{"name":"Alice"},"rating":2150},"black":{"user":{"name":"Bob"},"rating":2100}},"opening":{"eco":"C50","name":"Italian Game"},"pgn":"[Event \"Rated Blitz\"]\n\n1. e4 e5 2. Nf3 Nc6 3. Bc4 1-0"}
            not-valid-json
            {"id":"skip_variant","rated":true,"variant":"antichess","speed":"blitz","status":"draw","lastMoveAt":1700009000000,"pgn":"1. e3 e6 1/2-1/2"}
            {"id":"def67890","rated":true,"variant":"standard","speed":"rapid","status":"draw","lastMoveAt":1700000000000,"clock":{"initial":600,"increment":0},"players":{"white":{"user":{"name":"Bob"},"rating":2110},"black":{"user":{"name":"Alice"},"rating":2145}},"pgn":"1. d4 d5 2. c4 e6 1/2-1/2"}
        """.trimIndent()

        val games = LichessSyncClient.parseNdjsonGames(ndjson)
        assertEquals(2, games.size)
        val first = games[0]
        assertEquals("Lichess", first.site)
        assertEquals("Alice", first.whiteUsername)
        assertEquals(2150, first.whiteRating)
        assertEquals("1-0", first.resultScore)
        assertEquals("Win", first.outcomeFor("alice"))
        assertEquals("Loss", first.outcomeFor("bob"))
        assertEquals("3+2", first.timeControlDisplay)
        assertEquals("Italian Game", first.openingName)
        assertEquals("https://lichess.org/abc12345", first.url)

        val second = games[1]
        assertEquals("1/2-1/2", second.resultScore)
        assertEquals("Draw", second.outcomeFor("alice"))
        assertEquals("10 min", second.timeControlDisplay)
        assertTrue(second.pgn.contains("1. d4 d5 2. c4 e6"))
    }

    // ---- 4. Visual Board Editor Validation & Castling Sanitization ----

    @Test
    fun fenValidationDiagnosesIllegalPositionsAndSanitizesCastling() {
        val start = ChessBoardEngine.initialPosition(ChessVariant.STANDARD)
        assertNull(FenValidation.diagnoseForStockfish(start))
        assertEquals("KQkq", FenValidation.sanitizeCastlingRights(start.board, "KQkq"))

        // Remove White h1 rook -> drop 'K', keep 'Qkq'
        val noWRookH = start.board.copyOf().also { it[7] = null }
        assertEquals("Qkq", FenValidation.sanitizeCastlingRights(noWRookH, "KQkq"))

        // Missing Black king
        val noBKing = arrayOfNulls<Piece>(64).also { it[4] = Piece(PieceColor.WHITE, PieceType.KING) }
        val diagMissing = FenValidation.diagnoseForStockfish(ChessPosition(board = noBKing))
        assertNotNull(diagMissing)
        assertTrue(diagMissing!!.contains("Black", ignoreCase = true))

        // Pawn on rank 8
        val pawnRank8 = arrayOfNulls<Piece>(64).also {
            it[4] = Piece(PieceColor.WHITE, PieceType.KING)
            it[60] = Piece(PieceColor.BLACK, PieceType.KING)
            it[57] = Piece(PieceColor.WHITE, PieceType.PAWN)
        }
        assertNotNull(FenValidation.diagnoseForStockfish(ChessPosition(board = pawnRank8)))

        // Opponent king already in check (White to move, Black king attacked by White rook on e2)
        val oppInCheck = arrayOfNulls<Piece>(64).also {
            it[0] = Piece(PieceColor.WHITE, PieceType.KING)
            it[60] = Piece(PieceColor.BLACK, PieceType.KING)
            it[12] = Piece(PieceColor.WHITE, PieceType.ROOK)
        }
        val checkPos = ChessPosition(board = oppInCheck, sideToMove = PieceColor.WHITE)
        assertNotNull(FenValidation.diagnoseForStockfish(checkPos))
        assertNull(FenValidation.diagnoseForStockfish(checkPos.copy(sideToMove = PieceColor.BLACK)))
    }

    // ---- 5. Multi-Game PGN Splitting ----

    @Test
    fun splitMultiGamePgnHandlesMultipleGamesAndTagLikeTextInsideComments() {
        val multi = """
            [Event "Club Open"]
            [Date "2026.05.01"]
            [White "Alice"]
            [Black "Bob"]
            [Opening "Ruy Lopez"]
            [Result "1-0"]

            1. e4 e5 { [Event "Not a new game"] 1-0 } 2. Nf3 Nc6 3. Bb5 a6 1-0

            [Event "Club Open"]
            [Date "2026.05.02"]
            [White "Carol"]
            [Black "Dave"]
            [ECO "B20"]
            [Result "0-1"]

            1. e4 c5 2. Nf3 d6 0-1
        """.trimIndent()

        val entries = PgnParser.splitMultiGamePgn(multi)
        assertEquals(2, entries.size)
        assertEquals("Alice", entries[0].whiteName)
        assertEquals("Ruy Lopez", entries[0].opening)
        assertEquals("1-0", entries[0].result)
        assertTrue(entries[0].rawPgn.contains("Bb5"))
        assertEquals("Carol", entries[1].whiteName)
        assertEquals("B20", entries[1].opening)
        assertEquals("0-1", entries[1].result)
        assertEquals(1, PgnParser.splitMultiGamePgn(multi, maxGames = 1).size)
        assertTrue(PgnParser.splitMultiGamePgn("   \n ").isEmpty())
    }

    // ---- 6. Game Review Speed Presets & ETA ----

    @Test
    fun gameReviewSpeedPresetsAndEtaFormatting() = runBlocking {
        assertEquals(GameReviewSpeedPreset.BALANCED, GameReviewSpeedPreset.fromStored("unknown"))
        assertEquals(GameReviewSpeedPreset.FAST, GameReviewSpeedPreset.fromStored("FAST"))
        assertEquals(GameReviewSpeedPreset.QUICK, GameReviewSpeedPreset.fromStored("QUICK"))
        assertEquals(GameReviewSpeedPreset.MAXIMUM, GameReviewSpeedPreset.fromStored("MAXIMUM"))
        assertEquals(250, GameReviewSpeedPreset.QUICK.moveTimeMs)
        assertEquals(12, GameReviewSpeedPreset.QUICK.targetDepth)
        assertEquals(500, GameReviewSpeedPreset.FAST.moveTimeMs)
        assertEquals(16, GameReviewSpeedPreset.FAST.targetDepth)
        assertEquals(1200, GameReviewSpeedPreset.BALANCED.moveTimeMs)
        assertEquals(18, GameReviewSpeedPreset.BALANCED.targetDepth)
        assertEquals(2500, GameReviewSpeedPreset.THOROUGH.moveTimeMs)
        assertEquals(20, GameReviewSpeedPreset.THOROUGH.targetDepth)
        assertEquals(4500, GameReviewSpeedPreset.DEEP.moveTimeMs)
        assertEquals(22, GameReviewSpeedPreset.DEEP.targetDepth)
        assertEquals(8000, GameReviewSpeedPreset.MAXIMUM.moveTimeMs)
        assertEquals(24, GameReviewSpeedPreset.MAXIMUM.targetDepth)
        assertNull(GameReviewAnalyzer.estimateInitialEtaSec(0, GameReviewSpeedPreset.BALANCED))
        assertTrue(GameReviewAnalyzer.estimateInitialEtaSec(75, GameReviewSpeedPreset.MAXIMUM)!! < 300)

        assertEquals("", GameReviewAnalyzer.formatEta(null))
        assertEquals("Finishing…", GameReviewAnalyzer.formatEta(0))
        assertEquals("~14s left", GameReviewAnalyzer.formatEta(14))
        assertEquals("~2m 0s left", GameReviewAnalyzer.formatEta(120))
        assertEquals("~1m 5s left", GameReviewAnalyzer.formatEta(65))

        val parsed = PgnParser.parsePgn("1. e4 e5 2. Nf3 Nc6 *")!!
        val finalState = GameReviewAnalyzer.analyzeGameWithEvaluator(
            game = parsed,
            sessionId = 7L,
            preset = GameReviewSpeedPreset.FAST,
            onProgress = {}
        ) { pos, _ ->
            EngineEvaluation(
                fen = pos.toFen(),
                variant = ChessVariant.STANDARD,
                depth = 12,
                nodesEvaluated = 5_000L,
                scoreCpWhite = 20,
                pvLines = listOf(pvLine(1, "e2e4", "e4", 20))
            )
        }
        assertEquals(GameReviewSpeedPreset.FAST, finalState.speedPreset)
        assertNull(finalState.estimatedRemainingSec)
        assertEquals(NeuralMaiaRole.FUSION, NeuralMaiaRole.fromStored("FUSION"))
    }

    private fun pvLine(
        rank: Int,
        uci: String,
        san: String,
        cpWhite: Int,
        mateIn: Int? = null
    ) = PvLine(
        rank = rank,
        scoreCp = cpWhite,
        mateIn = mateIn,
        movesUci = listOf(uci),
        movesSan = listOf(san),
        bestMoveSpoken = san,
        pvSpoken = listOf(san),
        sourceEngine = "Stockfish 19 Full"
    )
}
