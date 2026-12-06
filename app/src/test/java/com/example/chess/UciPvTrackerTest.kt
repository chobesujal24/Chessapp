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

    @Test fun completedSnapshotRequiresMatchingBestMove() {
        val tracker = UciPvTracker(1)
        add(tracker, line(12, 1, "e2e4"))
        assertNull(tracker.snapshot("d2d4"))
        assertTrue(tracker.snapshot("e2e4")!!.isFinal)
        assertFalse(tracker.snapshot()!!.isFinal)
    }
}
