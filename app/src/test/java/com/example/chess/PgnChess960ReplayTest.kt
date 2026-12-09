package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * A Chess960 game must replay on its tagged start position (or fail clearly) — never on a
 * freshly randomised back rank, which silently corrupts the move list.
 */
class PgnChess960ReplayTest {
    private val standardStartFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    private fun pgnWithFen(fen: String?, moves: String = "1. e4 e5 2. Nf3 *"): String = buildString {
        appendLine("[Event \"Chess960 test\"]")
        appendLine("[Variant \"Chess960\"]")
        if (fen != null) {
            appendLine("[SetUp \"1\"]")
            appendLine("[FEN \"$fen\"]")
        }
        appendLine("[Result \"*\"]")
        appendLine()
        appendLine(moves)
    }

    @Test fun chess960WithoutFenTagIsRejectedInEveryMode() {
        assertNull(PgnParser.parsePgn(pgnWithFen(null), strict = false))
        assertNull(PgnParser.parsePgn(pgnWithFen(null), strict = true))
    }

    @Test fun chess960WithFenTagReplaysOnThatPosition() {
        val parsed = PgnParser.parsePgn(pgnWithFen(standardStartFen), strict = true)
        assertNotNull(parsed)
        parsed!!
        assertEquals(ChessVariant.CHESS960, parsed.variant)
        // Same parse pipeline as the parser itself: the tagged start, not a random back rank.
        assertEquals(
            FenValidation.parsePlayable(standardStartFen, ChessVariant.CHESS960)!!.toFen(),
            parsed.startPosition.toFen()
        )
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), parsed.plies.map { it.uci })
        assertEquals(4, parsed.positions.size)
    }

    @Test fun nonStandardChess960StartIsUsedVerbatim() {
        val fen = ChessBoardEngine.chess960StartFen(0)
        val parsed = PgnParser.parsePgn(pgnWithFen(fen, moves = "1. e4 e5 *"), strict = false)
        assertNotNull(parsed)
        parsed!!
        assertEquals(
            ChessBoardEngine.fromFen(fen, ChessVariant.CHESS960).toFen(),
            parsed.startPosition.toFen()
        )
        assertEquals(listOf("e2e4", "e7e5"), parsed.plies.map { it.uci })
    }

    @Test fun sanMoveListRequiresStartFenForChess960() {
        assertNull(PgnParser.parseSanMoveList(listOf("e4", "e5"), variant = ChessVariant.CHESS960))
        val parsed = PgnParser.parseSanMoveList(
            listOf("e4", "e5"), variant = ChessVariant.CHESS960, startFen = standardStartFen
        )
        assertNotNull(parsed)
        parsed!!
        assertEquals(2, parsed.plies.size)
        assertEquals(
            ChessBoardEngine.fromFen(standardStartFen, ChessVariant.CHESS960).toFen(),
            parsed.startPosition.toFen()
        )
    }

    @Test fun sanMoveListStillParsesStandardChessByDefault() {
        val parsed = PgnParser.parseSanMoveList(listOf("e4", "e5"))
        assertNotNull(parsed)
        parsed!!
        assertEquals(ChessVariant.STANDARD, parsed.variant)
        assertEquals(2, parsed.plies.size)
    }

    @Test fun fromMoveHistoryNeverRebuildsChess960FromRandomStart() {
        val start = ChessBoardEngine.initialPosition(ChessVariant.CHESS960, chess960Index = 0)
        val record = MoveRecord(ply = 1, uci = "e2e4", san = "e4", fenAfter = "", evalAfterCp = 0,
            quality = MoveQuality.GOOD)

        // Stored history present: replays on the stored start.
        val replayed = PgnParser.fromMoveHistory(
            moveHistory = listOf(record),
            positionHistory = listOf(start),
            currentPosition = start,
            variant = ChessVariant.CHESS960,
            result = "*"
        )
        assertNotNull(replayed)
        assertEquals(start.toFen(), replayed!!.startPosition.toFen())

        // Missing stored history: fail clearly instead of a random start.
        val rebuilt = PgnParser.fromMoveHistory(
            moveHistory = listOf(record),
            positionHistory = emptyList(),
            currentPosition = start,
            variant = ChessVariant.CHESS960,
            result = "*"
        )
        assertNull(rebuilt)
    }

    @Test fun gameReviewFallbackPositionIsDeterministicForChess960() {
        val state = GameReviewUiState(
            positions = emptyList(),
            variant = ChessVariant.CHESS960
        )
        val first = state.currentPosition
        val second = state.currentPosition
        assertEquals(first.toFen(), second.toFen())
        assertEquals(
            ChessBoardEngine.initialPosition(
                ChessVariant.CHESS960,
                chess960Index = ChessBoardEngine.CHESS960_STANDARD_INDEX
            ).toFen(),
            first.toFen()
        )
    }
}
