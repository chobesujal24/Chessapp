package com.example.chess

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class Tier2BookAndFeedbackRegressionTest {
    @Test fun polyglotIgnoresZeroWeightsAndDoesNotOverflowDuplicateWeights() {
        val start = ChessBoardEngine.initialPosition()
        val key = PolyglotOpeningBook.zobristHash(start)
        val out = ByteArrayOutputStream()
        val weighted = PolyglotOpeningBook.encodeRecord(key, 4, 1, 4, 3, weight = 65535)
        repeat(33_000) { out.write(weighted) }
        out.write(PolyglotOpeningBook.encodeRecord(key, 3, 1, 3, 3, weight = 0))
        val moves = PolyglotOpeningBook.fromBinBytes("large.bin", out.toByteArray()).getOrThrow().lookup(start)
        assertEquals(1, moves.size)
        assertEquals("e2e4", moves.single().uci)
        assertEquals(Int.MAX_VALUE, moves.single().weight)
        assertEquals(1f, moves.single().probability, 0.001f)
    }

    @Test fun unsortedBookIsSortedAndEpdDoesNotInventPercentages() {
        val start = ChessBoardEngine.initialPosition()
        val key = PolyglotOpeningBook.zobristHash(start)
        val records = ByteArrayOutputStream()
        for (n in 30 downTo 0) {
            records.write(PolyglotOpeningBook.encodeRecord(key + n.toLong(), 4, 1, 4, 3, weight = 1))
        }
        val book = PolyglotOpeningBook.fromBinBytes("unsorted.bin", records.toByteArray()).getOrThrow()
        assertEquals("e2e4", book.lookup(start).single().uci)
        assertTrue(book.lookup(start.copy(variant = ChessVariant.CHESS960)).isEmpty())
        val epd = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - bm e4 d4;"
        val moves = PolyglotOpeningBook.fromEpdText("test.epd", epd).getOrThrow().lookup(start)
        assertEquals(listOf("BK", "BK"), moves.map { it.badgeText })
    }

    @Test fun onDemandDoesNotLeakPremoveOrReply() {
        val pos = ChessBoardEngine.initialPosition()
        val eval = EngineEvaluation(
            fen = pos.toFen(), variant = pos.variant, depth = 2, nodesEvaluated = 100, scoreCpWhite = 20,
            premoveUci = "e2e4", premoveSan = "e4", premoveSpoken = "e four",
            opponentReplyUci = "e7e5", opponentReplySan = "e5", maiaPredictionSpoken = "e four"
        )
        val hidden = HintFilters.filterForDisplay(eval, PieceColor.WHITE, PieceColor.WHITE, false, true, null, false, false)!!
        assertNull(hidden.premoveUci)
        assertNull(hidden.premoveSan)
        assertNull(hidden.premoveSpoken)
        assertNull(hidden.maiaPredictionSpoken)
        assertNull(hidden.opponentReplyUci)
    }

    @Test fun feedbackUsesTerminalMateSignAndRejectsMixedEngineScores() {
        val before = EngineEvaluation(
            fen = ChessBoardEngine.STANDARD_START_FEN, variant = ChessVariant.STANDARD,
            depth = 10, nodesEvaluated = 1000, scoreCpWhite = 20,
            activeEngineNames = listOf("Stockfish 19 Full (local)")
        )
        val matedBlack = before.copy(scoreCpWhite = 30000, mateIn = 0, activeEngineNames = listOf("Local rules"))
        val matedWhite = matedBlack.copy(scoreCpWhite = -30000)
        assertEquals(0, BoardTacticalAnalyzer.classifyLiveMove(PieceColor.WHITE, before, matedBlack, "e2e4")!!.second)
        assertEquals(MoveQuality.BLUNDER, BoardTacticalAnalyzer.classifyLiveMove(PieceColor.WHITE, before, matedWhite, "e2e4")!!.first)
        assertNull(BoardTacticalAnalyzer.classifyLiveMove(PieceColor.WHITE, before, before.copy(activeEngineNames = listOf("Local Kotlin search")), "e2e4"))
    }

    @Test fun managedUciOptionsCannotOverrideProfile() {
        for (name in listOf("MultiPV", "Threads", "Hash", "UCI_Chess960", "UCI_Variant", "Skill Level")) {
            assertNull(UciSearchSettings.sanitizeCustomOption(name, "1"))
        }
        assertEquals("Contempt" to "25", UciSearchSettings.sanitizeCustomOption("Contempt", "25"))
    }
}
