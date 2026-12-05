package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class GameStyleLearnerTest {
    private val gameOne = """
        [Event "One"]
        [White "Alice"]
        [Black "Bob"]

        1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 4. Ba4 Nf6 5. O-O Be7 6. Re1 b5
        7. Bb3 d6 8. c3 O-O 9. h3 Nb8 10. d4 Nbd7 11. c4 *
    """.trimIndent()
    private val gameTwo = """
        [Event "Two"]
        [White "Bob"]
        [Black "Alice"]

        1. d4 d5 2. c4 e6 3. Nc3 Nf6 4. Bg5 Be7 5. e3 O-O 6. Nf3 h6
        7. Bh4 b6 8. Bd3 Bb7 9. O-O Nbd7 10. Rc1 c5 11. Qe2 *
    """.trimIndent()

    @Test fun learnsOnlySelectedPlayerAndDeduplicates() {
        val report = GameStyleLearner.learn("$gameOne\n\n$gameTwo\n\n$gameOne", "ALICE", StylePlayerSide.AUTO)
        assertEquals(2, report.games)
        assertEquals(21, report.moves)
        assertEquals(2, report.castledGames)
        assertEquals(1, report.duplicates)
        assertTrue(report.aggression!! in 0f..1f)
        assertTrue(report.sharpness!! in 0f..1f)
    }

    @Test fun requiresDistinctLegalStandardGamesAndEnoughMoves() {
        assertTrue(runCatching { GameStyleLearner.learn("$gameOne\n$gameOne", "Alice", StylePlayerSide.AUTO) }.isFailure)
        assertTrue(runCatching { GameStyleLearner.learn("$gameOne\n$gameTwo", "Other", StylePlayerSide.AUTO) }.isFailure)
        assertTrue(runCatching { GameStyleLearner.learn("$gameOne\n$gameTwo", "", StylePlayerSide.AUTO) }.isFailure)
        val variant = gameTwo.replace("[Event", "[Variant \"Crazyhouse\"]\n[Event")
        assertTrue(runCatching { GameStyleLearner.learn("$gameOne\n$variant", "Alice", StylePlayerSide.AUTO) }.isFailure)
        val illegal = gameTwo.replace("11. Qe2", "11. Qh8")
        assertTrue(runCatching { GameStyleLearner.learn("$gameOne\n$illegal", "Alice", StylePlayerSide.AUTO) }.isFailure)
    }

    @Test fun explicitSideWorksWithoutPlayerNames() {
        val report = GameStyleLearner.learn("$gameOne\n$gameTwo", "", StylePlayerSide.WHITE)
        assertEquals(22, report.moves)
        assertEquals(2, report.games)
        assertTrue(runCatching { GameStyleLearner.learn("$gameOne\n$gameTwo", "Alice", StylePlayerSide.WHITE) }.isFailure)
    }

    @Test fun inputLimitsAndCancellationAreEnforced() {
        assertTrue(runCatching { GameStyleLearner.splitGames("x".repeat(GameStyleLearner.MAX_PGN_CHARS + 1)) }.isFailure)
        var checkpoints = 0
        assertTrue(runCatching {
            GameStyleLearner.learn("$gameOne\n$gameTwo", "Alice", StylePlayerSide.AUTO) {
                if (++checkpoints > 3) throw IllegalStateException("cancel")
            }
        }.isFailure)
    }
}
