package com.example

import com.example.chess.ChessBoardEngine
import com.example.chess.ChessVariant
import com.example.chess.GameTermination
import com.example.chess.PuzzleSource
import com.example.chess.TacticalPuzzleClient
import com.example.data.AcasLocalRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TacticalPuzzleTest {

    @Test
    fun offlinePuzzlePack_all12PuzzlesHaveLegalCompleteSolutions() {
        val pack = TacticalPuzzleClient.offlinePuzzlePack
        assertEquals(12, pack.size)

        pack.forEach { puzzle ->
            var pos = ChessBoardEngine.fromFen(puzzle.puzzleStartFen, ChessVariant.STANDARD)
            assertTrue("Puzzle ${puzzle.id} must have at least 1 solution move", puzzle.solutionUci.isNotEmpty())

            puzzle.solutionUci.forEachIndexed { idx, uci ->
                val legal = ChessBoardEngine.generateLegalMoves(pos)
                val matched = legal.firstOrNull { it.uci.equals(uci, ignoreCase = true) }
                assertNotNull(
                    "Illegal move '$uci' at step $idx in offline puzzle '${puzzle.id}' (FEN=${pos.toFen()})",
                    matched
                )
                pos = ChessBoardEngine.applyMoveUnchecked(pos, matched!!)
            }

            if (puzzle.themes.any { it.contains("Mate", ignoreCase = true) }) {
                val status = ChessBoardEngine.evaluateGameStatus(pos, emptyList())
                assertEquals(
                    "Mate-themed puzzle '${puzzle.id}' should end in checkmate",
                    GameTermination.CHECKMATE,
                    status.termination
                )
            }
        }
    }

    @Test
    fun parseChessComJson_resolvesSanSolutionCorrectly() {
        val client = TacticalPuzzleClient()
        val sampleJson = """
            {
              "title": "Back-Rank Mate Test",
              "url": "https://www.chess.com/daily-chess-puzzle/test",
              "publish_time": 1733300000,
              "fen": "3r2k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1",
              "pgn": "[Event \"Daily\"]\r\n1. Qe8+ Rxe8 2. Rxe8# 1-0"
            }
        """.trimIndent()

        val parsed = client.parseChessComJson(sampleJson, PuzzleSource.CHESSCOM_DAILY, "2026-12-04")
        assertNotNull(parsed)
        assertEquals(listOf("e2e8", "d8e8", "e1e8"), parsed!!.solutionUci)
        assertTrue(parsed.themes.any { it.contains("Mate") })
    }

    @Test
    fun parseLichessDailyJson_resolvesInitialPlyAndSetupMove() {
        val client = TacticalPuzzleClient()
        val sampleJson = """
            {
              "game": {
                "id": "abcd1234",
                "perf": { "name": "Blitz" },
                "pgn": "e4 e5 Qh5 Nc6 Bc4 Nf6"
              },
              "puzzle": {
                "id": "scholars1",
                "rating": 900,
                "initialPly": 5,
                "solution": ["h5f7"],
                "themes": ["mateIn1", "short"]
              }
            }
        """.trimIndent()

        val parsed = client.parseLichessDailyJson(sampleJson, "2026-12-04")
        assertNotNull(parsed)
        assertEquals("g8f6", parsed!!.setupMoveUci)
        assertEquals(listOf("h5f7"), parsed.solutionUci)
    }

    @Test
    fun fenKeyOf_preservesCastlingRights() {
        val withCastle = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"
        val withoutCastle = "r3k2r/8/8/8/8/8/8/R3K2R w - - 0 1"
        assertEquals("r3k2r/8/8/8/8/8/8/R3K2R w KQkq", AcasLocalRepository.fenKeyOf(withCastle))
        assertEquals("r3k2r/8/8/8/8/8/8/R3K2R w -", AcasLocalRepository.fenKeyOf(withoutCastle))
        assertTrue(AcasLocalRepository.fenKeyOf(withCastle) != AcasLocalRepository.fenKeyOf(withoutCastle))
    }
    @Test
    fun lichessRejectsIncompleteOrMalformedSolutions() {
        val client = TacticalPuzzleClient()
        fun payload(solution: String) = """
            { "game": { "id": "test", "pgn": "e4 e5 Qh5 Nc6 Bc4 Nf6" },
              "puzzle": { "id": "test", "initialPly": 5, "solution": [$solution] } }
        """.trimIndent()
        assertNull(client.parseLichessDailyJson(payload("\"h5f7\", \"a1a8\""), "2026-12-04"))
        assertNull(client.parseLichessDailyJson(payload("\"h5f7\", \"invalid\""), "2026-12-04"))
        assertNull(client.parseLichessDailyJson(payload("\"h5f7\", null"), "2026-12-04"))
        assertNull(client.parseLichessDailyJson(payload("\"a1a8\""), "2026-12-04"))
        assertNull(client.parseLichessDailyJson(payload("\"h5f7\"").replace("e4 e5", "e4 badmove e5"), "2026-12-04"))
    }

    @Test
    fun chessComRejectsUnparseableLaterMove() {
        val json = """
            { "title": "Test", "fen": "3r2k1/5ppp/8/8/8/8/4QPPP/4R1K1 w - - 0 1",
              "pgn": "1. Qe8+ Rxe8 2. Rxe8# Qa9" }
        """.trimIndent()
        assertNull(TacticalPuzzleClient().parseChessComJson(json, PuzzleSource.CHESSCOM_DAILY, "2026-12-04"))
    }

}
