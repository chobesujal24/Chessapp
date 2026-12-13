package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class UciPvTrackerTest {
    private val pos = ChessBoardEngine.initialPosition()
    private fun line(depth: Int, rank: Int, move: String, bound: String = ""): String =
        "info depth $depth multipv $rank score cp 15 $bound nodes 900 pv $move"
    private fun add(tracker: UciPvTracker, s: String) = tracker.accept(s,
        PersistentUciWsClient.parseUciInfoLine(s, pos, "test")!!)

    @Test fun rejectsBoundsAndDoesNotMixDepths() {
        val tracker = UciPvTracker(2)
        assertFalse(add(tracker, line(9, 1, "e2e4", "lowerbound")))
        assertNull(tracker.snapshot())
        add(tracker, line(9, 1, "e2e4")); add(tracker, line(9, 2, "d2d4"))
        add(tracker, line(10, 1, "g1f3"))
        assertEquals(9, tracker.snapshot()!!.depth)
        assertEquals(listOf("e2e4", "d2d4"), tracker.snapshot()!!.pvLines.map { it.movesUci.first() })
        add(tracker, line(10, 2, "e2e4"))
        assertEquals(10, tracker.snapshot()!!.depth)
        assertEquals(listOf("g1f3", "e2e4"), tracker.snapshot()!!.pvLines.map { it.movesUci.first() })
    }

    @Test fun parsesFusionCandidateRankBeyondTen() {
        val parsed = PersistentUciWsClient.parseUciInfoLine(line(8, 16, "e2e4"), pos, "test")
        assertEquals(16, parsed!!.rank)
        assertEquals(16, parsed.pvLine.rank)
    }

    @Test fun completedSnapshotRequiresMatchingBestMove() {
        val tracker = UciPvTracker(1)
        add(tracker, line(12, 1, "e2e4"))
        assertNull(tracker.snapshot("d2d4"))
        assertTrue(tracker.snapshot("e2e4")!!.isFinal)
        assertFalse(tracker.snapshot()!!.isFinal)
    }

    @Test fun finalSnapshotFallsBackAfterMidIterationFailHigh() {
        val tracker = UciPvTracker(2)
        add(tracker, line(11, 1, "e2e4"))
        add(tracker, line(11, 2, "d2d4"))
        // Movetime expires immediately after a depth-12 lowerbound fail-high on c2c4.
        assertFalse(add(tracker, line(12, 1, "c2c4", "lowerbound")))
        assertNull(tracker.snapshot("c2c4"))

        // The deepest fully completed exact depth is still a valid terminal fallback.
        val fallback = tracker.finalSnapshot("c2c4")
        assertNotNull(fallback)
        assertEquals(11, fallback!!.depth)
        assertEquals(listOf("e2e4", "d2d4"), fallback.pvLines.map { it.movesUci.first() })
        assertTrue(fallback.isFinal)

        // Once an exact depth matching bestMove completes, prefer that depth.
        add(tracker, line(12, 1, "c2c4"))
        add(tracker, line(12, 2, "e2e4"))
        val matched = tracker.finalSnapshot("c2c4")
        assertNotNull(matched)
        assertEquals(12, matched!!.depth)
        assertEquals("c2c4", matched.pvLines.first().movesUci.first())
        assertTrue(matched.isFinal)
    }
    @Test fun boundedOnlySearchHasNoExactFinalSnapshot() {
        for (bound in listOf("lowerbound", "upperbound")) {
            val tracker = UciPvTracker(1)
            assertFalse(add(tracker, line(1, 1, "e2e4", bound)))
            assertNull(tracker.finalSnapshot("e2e4"))
        }
    }

    @Test fun matchingExactBestMoveTakesPriorityOverDeeperUnmatchedDepth() {
        val tracker = UciPvTracker(1)
        add(tracker, line(9, 1, "d2d4"))
        add(tracker, line(10, 1, "e2e4"))
        assertFalse(add(tracker, line(11, 1, "d2d4", "upperbound")))
        val final = tracker.finalSnapshot("d2d4")!!
        assertEquals(9, final.depth)
        assertEquals("d2d4", final.pvLines.single().movesUci.first())
        assertTrue(final.isFinal)
        assertFalse(tracker.snapshot()!!.isFinal)
    }

}
