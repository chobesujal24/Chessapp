package com.example

import com.example.chess.BoardTacticalAnalyzer
import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.ConcealTrigger
import com.example.chess.EngineEvaluation
import com.example.chess.HintFilters
import com.example.chess.MoveQuality
import com.example.chess.OpeningBookFormat
import com.example.chess.OpeningExplorer
import com.example.chess.PersistentUciWsClient
import com.example.chess.PieceColor
import com.example.chess.PieceSafetyState
import com.example.chess.PolyglotOpeningBook
import com.example.chess.PvLine
import com.example.chess.Square
import com.example.chess.UciSearchSettings
import com.example.coach.CoachIntelligence
import com.example.live.LiveChessSite
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream

/**
 * Comprehensive unit test suite covering all 6 Tier 2 roadmap features:
 *  #6 Hint filters & conceal gesture
 *  #7 Live move feedback & hanging/capturable piece markers
 *  #8 Polyglot (.bin) & annotated (.epd) opening books + expanded ECO database
 *  #9 Expanded LiveChessSite targets & orientation/player-color decoupling
 *  #10 Pena-style AI Coach upgrades (concept citations, square highlighting, move hiding, fact check)
 *  #11 go nodes N search caps, custom UCI option sanitization, and A.C.A.S. WS JSON envelope unwrapping
 */
@RunWith(RobolectricTestRunner::class)
class Tier2FeaturesTest {

    // -------------------------------------------------------------------------
    // #8: Polyglot official 9-vector Zobrist hash verification + .bin / .epd books
    // -------------------------------------------------------------------------

    @Test
    fun polyglotZobristMatchesAllNineOfficialSpecVectors() {
        val vectors = listOf(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1" to 0x463b96181691fc9cUL.toLong(),
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1" to 0x823c9b50fd114196UL.toLong(),
            "rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 2" to 0x0756b94461c50fb0UL.toLong(),
            "rnbqkbnr/ppp1pppp/8/3pP3/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 2" to 0x662fafb965db29d4UL.toLong(),
            "rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPP1PPP/RNBQKBNR w KQkq f6 0 3" to 0x22a48b5a8e47ff78UL.toLong(),
            "rnbqkbnr/ppp1p1pp/8/3pPp2/8/8/PPPPKPPP/RNBQ1BNR b kq - 0 3" to 0x652a607ca3f242c1UL.toLong(),
            "rnbq1bnr/ppp1pkpp/8/3pPp2/8/8/PPPPKPPP/RNBQ1BNR w - - 0 4" to 0x00fdd303c946bdd9UL.toLong(),
            "rnbqkbnr/p1pppppp/8/8/PpP4P/8/1P1PPPP1/RNBQKBNR b KQkq c3 0 3" to 0x3c8123ea7b067637UL.toLong(),
            "rnbqkbnr/p1pppppp/8/8/P6P/R1p5/1P1PPPP1/1NBQKBNR b Kkq - 0 4" to 0x5c3f9b829b279560UL.toLong()
        )
        vectors.forEachIndexed { idx, (fen, expected) ->
            val pos = ChessBoardEngine.fromFen(fen, ChessVariant.STANDARD)
            val actual = PolyglotOpeningBook.zobristHash(pos)
            assertEquals(
                "Vector #$idx ($fen) hash mismatch",
                expected.toULong().toString(16),
                actual.toULong().toString(16)
            )
        }
    }

    @Test
    fun polyglotBinEncodeSortAndLookupWeightedMoves() {
        val startPos = ChessBoardEngine.fromFen(ChessBoardEngine.STANDARD_START_FEN, ChessVariant.STANDARD)
        val startKey = PolyglotOpeningBook.zobristHash(startPos)
        val afterE4 = ChessBoardEngine.fromFen(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1",
            ChessVariant.STANDARD
        )
        val afterE4Key = PolyglotOpeningBook.zobristHash(afterE4)

        // Deliberately write records in UNSORTED key order to verify unsigned 64-bit sort
        val buf = ByteArrayOutputStream()
        buf.write(PolyglotOpeningBook.encodeRecord(afterE4Key, fromFile = 2, fromRank = 6, toFile = 2, toRank = 4, weight = 80)) // c7c5
        buf.write(PolyglotOpeningBook.encodeRecord(startKey, fromFile = 3, fromRank = 1, toFile = 3, toRank = 3, weight = 30))   // d2d4
        buf.write(PolyglotOpeningBook.encodeRecord(startKey, fromFile = 4, fromRank = 1, toFile = 4, toRank = 3, weight = 70))   // e2e4

        val book = PolyglotOpeningBook.fromBinBytes("test.bin", buf.toByteArray()).getOrThrow()
        assertEquals(OpeningBookFormat.POLYGLOT_BIN, book.format)
        assertEquals(3, book.entryCount)

        val startMoves = book.lookup(startPos)
        assertEquals(2, startMoves.size)
        assertEquals("e2e4", startMoves[0].uci)
        assertEquals("e4", startMoves[0].san)
        assertEquals(0.70f, startMoves[0].probability, 0.01f)
        assertEquals("70%", startMoves[0].badgeText)
        assertEquals("d2d4", startMoves[1].uci)

        val replyMoves = book.lookup(afterE4)
        assertEquals(1, replyMoves.size)
        assertEquals("c7c5", replyMoves[0].uci)
        assertEquals("c5", replyMoves[0].san)
    }

    @Test
    fun polyglotDecodesCastlingToStandardKingDestination() {
        val pos = ChessBoardEngine.fromFen(
            "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1",
            ChessVariant.STANDARD
        )
        val key = PolyglotOpeningBook.zobristHash(pos)
        // Encode king-takes-rook e1h1 (standard Polyglot kingside castling format)
        val bytes = PolyglotOpeningBook.encodeRecord(key, fromFile = 4, fromRank = 0, toFile = 7, toRank = 0, weight = 100)
        val book = PolyglotOpeningBook.fromBinBytes("castle.bin", bytes).getOrThrow()
        val hits = book.lookup(pos)
        assertEquals(1, hits.size)
        assertEquals("e1g1", hits[0].uci)
    }

    @Test
    fun epdOpeningBookParsesBestMovesAndAnnotations() {
        val epd = """
            rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - bm e4 d4; c0 "Main line";
            rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - bm c5 e5;
        """.trimIndent()
        val book = PolyglotOpeningBook.fromEpdText("repertoire.epd", epd).getOrThrow()
        assertEquals(OpeningBookFormat.EPD, book.format)
        assertEquals(2, book.entryCount)

        val startPos = ChessBoardEngine.fromFen(ChessBoardEngine.STANDARD_START_FEN, ChessVariant.STANDARD)
        val hits = book.lookup(startPos)
        assertEquals(2, hits.size)
        assertEquals("e2e4", hits[0].uci)
        assertEquals("d2d4", hits[1].uci)
    }

    @Test
    fun expandedEcoDatabaseRecognizesAddedClassicOpenings() {
        // B90 Sicilian Najdorf: 1.e4 c5 2.Nf3 d6 3.d4 cxd4 4.Nxd4 Nf6 5.Nc3 a6
        val najdorfMoves = listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6", "b1c3", "a7a6")
        var pos = ChessBoardEngine.fromFen(ChessBoardEngine.STANDARD_START_FEN, ChessVariant.STANDARD)
        for (uci in najdorfMoves) {
            val mv = ChessBoardEngine.generateLegalMoves(pos).first { it.uci == uci }
            pos = ChessBoardEngine.applyMove(pos, mv)!!
        }
        val rec = OpeningExplorer.recognize(najdorfMoves, pos)
        assertNotNull(rec)
        assertEquals("B90", rec!!.eco)
    }

    // -------------------------------------------------------------------------
    // #7: Hanging piece markers & live move feedback
    // -------------------------------------------------------------------------

    @Test
    fun hangingPieceAnalyzerFlagsLooseFriendlyAndEnemyPieces() {
        // White knight on e4 attacked by Black rook on e8 with no White defender;
        // Black bishop on c5 attacked by White queen on c1 with no Black defender.
        val pos = ChessBoardEngine.fromFen(
            "4r1k1/8/8/2b5/4N3/8/8/2Q3K1 w - - 0 1",
            ChessVariant.STANDARD
        )
        val markers = BoardTacticalAnalyzer.findHangingPieces(pos, PieceColor.WHITE)
        val knightMarker = markers.firstOrNull { it.square == Square.fromAlgebraic("e4") }
        val bishopMarker = markers.firstOrNull { it.square == Square.fromAlgebraic("c5") }
        assertNotNull("Expected loose White knight on e4 to be flagged", knightMarker)
        assertEquals(PieceSafetyState.HANGING_FRIENDLY, knightMarker!!.state)
        assertNotNull("Expected loose Black bishop on c5 to be flagged", bishopMarker)
        assertEquals(PieceSafetyState.HANGING_ENEMY, bishopMarker!!.state)
    }

    @Test
    fun liveMoveFeedbackClassifiesBestAndBlunderAndSkipsPolicyOnly() {
        val prev = EngineEvaluation(
            fen = ChessBoardEngine.STANDARD_START_FEN,
            variant = ChessVariant.STANDARD,
            depth = 14,
            nodesEvaluated = 100_000L,
            scoreCpWhite = 35,
            pvLines = listOf(
                PvLine(
                    rank = 1,
                    scoreCp = 35,
                    movesUci = listOf("e2e4"),
                    movesSan = listOf("e4"),
                    bestMoveSpoken = "e4",
                    pvSpoken = listOf("e4")
                )
            )
        )
        val afterGood = prev.copy(scoreCpWhite = 30)
        val best = BoardTacticalAnalyzer.classifyLiveMove(PieceColor.WHITE, prev, afterGood, "e2e4")
        assertNotNull(best)
        assertEquals(MoveQuality.BEST, best!!.first)

        val afterBlunder = prev.copy(scoreCpWhite = -420)
        val blunder = BoardTacticalAnalyzer.classifyLiveMove(PieceColor.WHITE, prev, afterBlunder, "g2g4")
        assertNotNull(blunder)
        assertEquals(MoveQuality.BLUNDER, blunder!!.first)
        assertTrue(blunder.second >= 400)

        // Policy-only Maia evals should return null instead of bogus cp loss
        val maiaOnly = prev.copy(
            pvLines = listOf(
                PvLine(
                    rank = 1,
                    scoreCp = 0,
                    movesUci = listOf("e2e4"),
                    movesSan = listOf("e4"),
                    bestMoveSpoken = "e4",
                    pvSpoken = listOf("e4"),
                    policyProbability = 0.52f
                )
            )
        )
        assertNull(BoardTacticalAnalyzer.classifyLiveMove(PieceColor.WHITE, maiaOnly, afterBlunder, "g2g4"))
    }

    // -------------------------------------------------------------------------
    // #6: Hint filters & conceal gesture triggers
    // -------------------------------------------------------------------------

    @Test
    fun hintFiltersRespectConcealedOwnTurnAndMovesOnDemand() {
        val pos = ChessBoardEngine.fromFen(ChessBoardEngine.STANDARD_START_FEN, ChessVariant.STANDARD)
        val eval = EngineEvaluation(
            fen = pos.toFen(),
            variant = ChessVariant.STANDARD,
            depth = 12,
            nodesEvaluated = 50_000L,
            scoreCpWhite = 30,
            pvLines = listOf(
                PvLine(1, 30, null, listOf("e2e4"), listOf("e4"), "e4", listOf("e4")),
                PvLine(2, 25, null, listOf("d2d4"), listOf("d4"), "d4", listOf("d4"))
            ),
            maiaPredictionUci = "e2e4",
            maiaPredictionSan = "e4"
        )

        // Concealed returns null
        assertNull(
            HintFilters.filterForDisplay(eval, pos.sideToMove, PieceColor.WHITE, false, false, null, concealed = true, delayPending = false)
        )

        // Delay pending returns null
        assertNull(
            HintFilters.filterForDisplay(eval, pos.sideToMove, PieceColor.WHITE, false, false, null, concealed = false, delayPending = true)
        )

        // Only own turn hides hints when it is White's turn but player is Black
        assertNull(
            HintFilters.filterForDisplay(eval, pos.sideToMove, PieceColor.BLACK, true, false, null, concealed = false, delayPending = false)
        )

        // Moves on demand hides arrows until user selects a square, then filters to that square
        val noneSelected = HintFilters.filterForDisplay(eval, pos.sideToMove, PieceColor.WHITE, false, true, null, false, false)
        assertNotNull(noneSelected)
        assertTrue(noneSelected!!.pvLines.isEmpty())

        val e2Selected = HintFilters.filterForDisplay(
            eval, pos.sideToMove, PieceColor.WHITE, false, true, Square.fromAlgebraic("e2"), false, false
        )
        assertEquals(1, e2Selected!!.pvLines.size)
        assertEquals("e2e4", e2Selected.pvLines[0].movesUci[0])

        assertEquals(ConcealTrigger.OFF, ConcealTrigger.fromId("off"))
        assertEquals(ConcealTrigger.DOUBLE_TAP, ConcealTrigger.fromId("double_tap"))
        assertEquals(ConcealTrigger.LONG_PRESS, ConcealTrigger.fromId("long_press"))
        assertEquals(ConcealTrigger.DOUBLE_TAP, ConcealTrigger.fromId("unknown_id"))
        assertEquals(PieceColor.BLACK, HintFilters.flipSideToMove(pos).sideToMove)
    }

    // -------------------------------------------------------------------------
    // #9: Expanded LiveChessSite entries
    // -------------------------------------------------------------------------

    @Test
    fun liveChessSiteIncludesAllEightSupportedPlatforms() {
        assertEquals(8, LiveChessSite.entries.size)
        val ids = LiveChessSite.entries.map { it.name }.toSet()
        assertTrue(ids.containsAll(setOf(
            "CHESS_COM", "LICHESS", "PYCHESS", "PLAYSTRATEGY",
            "CHESSTEMPO", "CHESS_ORG", "PAPERGAMES", "CHESS_NET"
        )))
    }

    // -------------------------------------------------------------------------
    // #10: Pena-style Coach intelligence
    // -------------------------------------------------------------------------

    @Test
    fun coachIntelligenceExtractsSquaresConceptsRedactsAndFactChecks() {
        val text = "Look at the pin on d6 and the outpost on e5! Consider Nf3 or e2e4 to control the open file."
        val squares = CoachIntelligence.extractHighlightedSquares(text)
        assertTrue(squares.contains("d6"))
        assertTrue(squares.contains("e5"))

        val concepts = CoachIntelligence.extractConceptCitations(text)
        assertTrue(concepts.any { it.equals("Pin", ignoreCase = true) })
        assertTrue(concepts.any { it.equals("Outpost", ignoreCase = true) })
        assertTrue(concepts.any { it.equals("Open File", ignoreCase = true) })

        val redacted = CoachIntelligence.redactExactMoves(text, bestMoveSan = "Nf3", bestMoveUci = "e2e4")
        assertFalse(redacted.contains("Nf3"))
        assertFalse(redacted.contains("e2e4"))

        // Fact-check catches false mate-in-1 claim in the starting position
        val startPos = ChessBoardEngine.fromFen(ChessBoardEngine.STANDARD_START_FEN, ChessVariant.STANDARD)
        val startEval = EngineEvaluation(
            fen = startPos.toFen(),
            variant = ChessVariant.STANDARD,
            depth = 12,
            nodesEvaluated = 10_000L,
            scoreCpWhite = 25,
            mateIn = null
        )
        val warning = CoachIntelligence.factCheckCoachReply(
            "White has forced mate in 1 here!",
            startPos,
            startEval
        )
        assertNotNull(warning)
    }

    // -------------------------------------------------------------------------
    // #11: go nodes N, UCI custom option sanitization, and A.C.A.S. WS JSON frames
    // -------------------------------------------------------------------------

    @Test
    fun uciSearchSettingsBuildsGoNodesAndSanitizesOptions() {
        assertEquals("go nodes 250000 depth 20 movetime 5000", UciSearchSettings.goCommand(depth = 20, moveTimeMs = 5000, nodes = 250_000L))
        assertEquals("go movetime 2500 depth 18", UciSearchSettings.goCommand(depth = 18, moveTimeMs = 2500, nodes = 0L))

        assertEquals("Contempt" to "25", UciSearchSettings.sanitizeCustomOption(" Contempt ", " 25 "))
        // Reject newline injection & reserved file-path keys
        assertNull(UciSearchSettings.sanitizeCustomOption("Hash\nquit", "64"))
        assertNull(UciSearchSettings.sanitizeCustomOption("EvalFile", "/etc/passwd"))
        assertNull(UciSearchSettings.sanitizeCustomOption("SyzygyPath", "/tmp"))
    }

    @Test
    fun persistentUciWsClientUnwrapsRawAndAcasJsonFrames() {
        assertEquals(
            listOf("uciok"),
            PersistentUciWsClient.unwrapIncomingUciLines("uciok")
        )
        assertEquals(
            listOf("info depth 12 score cp 35 pv e2e4", "bestmove e2e4"),
            PersistentUciWsClient.unwrapIncomingUciLines(
                """{"type":"uci","data":"info depth 12 score cp 35 pv e2e4\nbestmove e2e4"}"""
            )
        )
        assertEquals(
            listOf("readyok"),
            PersistentUciWsClient.unwrapIncomingUciLines("""{"message":"readyok"}""")
        )
    }
}
