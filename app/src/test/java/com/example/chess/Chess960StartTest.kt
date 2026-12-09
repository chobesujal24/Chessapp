package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class Chess960StartTest {
    private fun backRank(index: Int) = ChessBoardEngine.chess960StartFen(index).substringBefore('/')

    @Test fun knownScharnaglIndices() {
        assertEquals("rnbqkbnr", backRank(ChessBoardEngine.CHESS960_STANDARD_INDEX))
        assertEquals("bbqnnrkr", backRank(0))
        assertEquals("rkrnnqbb", backRank(959))
    }

    @Test fun allIndicesAreDistinctAndLegal() {
        val ranks = (0..959).map(::backRank)
        assertEquals(960, ranks.toSet().size)
        for (rank in ranks) {
            val bishops = rank.indices.filter { rank[it] == 'b' }
            assertEquals(rank, 2, bishops.size)
            assertTrue(rank, bishops[0] % 2 != bishops[1] % 2)
            val rooks = rank.indices.filter { rank[it] == 'r' }
            val king = rank.indexOf('k')
            assertTrue(rank, rooks.size == 2 && rooks[0] < king && king < rooks[1])
            assertEquals(rank, 2, rank.count { it == 'n' })
            assertEquals(rank, 1, rank.count { it == 'q' })
        }
    }

    @Test fun sameIndexRebuildsSamePosition() {
        val first = ChessBoardEngine.initialPosition(ChessVariant.CHESS960, chess960Index = 123).toFen()
        val second = ChessBoardEngine.initialPosition(ChessVariant.CHESS960, chess960Index = 123).toFen()
        assertEquals(first, second)
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR",
            ChessBoardEngine.initialPosition(ChessVariant.CHESS960, ChessBoardEngine.CHESS960_STANDARD_INDEX).toFen().substringBefore(' ')
        )
        assertTrue(ChessBoardEngine.generateLegalMoves(ChessBoardEngine.initialPosition(ChessVariant.CHESS960, 0)).size >= 18)
    }

    @Test fun rejectsOutOfRangeIndex() {
        assertThrows(IllegalArgumentException::class.java) { ChessBoardEngine.chess960StartFen(960) }
        assertThrows(IllegalArgumentException::class.java) { ChessBoardEngine.chess960StartFen(-1) }
    }
}
