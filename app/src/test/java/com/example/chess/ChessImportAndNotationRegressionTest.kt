package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class ChessImportAndNotationRegressionTest {
    @Test fun fenValidationPreservesBoardAndRejectsMalformedInputs() {
        val start = ChessBoardEngine.STANDARD_START_FEN
        assertEquals(start, FenValidation.parse(start, ChessVariant.STANDARD)?.toFen())
        assertNotNull(FenValidation.parse("4k3/8/8/8/8/8/8/4K3 w - -", ChessVariant.STANDARD))
        listOf("not a fen", "9/8/8/8/8/8/8/4K2k w - - 0 1",
            "4k3/8/8/8/8/8/8/4K3 x - - 0 1", "8/8/8/8/8/8/8/4K3 w - - 0 1",
            "4k3/8/8/8/8/8/8/4K3 w - e3 0 1", "4k3/8/8/8/8/8/8/4K3 w - - -1 1",
            "4k3/8/8/8/8/8/8/4K3 w - - 0 0", "4k3/8/8/8/8/8/8/4K3 w - - 0 1 extra")
            .forEach { assertNull(it, FenValidation.parse(it, ChessVariant.STANDARD)) }
        assertNotNull(FenValidation.parse("4k3/8/8/8/8/8/4q~3/4K3[PNp] w - - 0 1", ChessVariant.CRAZYHOUSE))
        assertNotNull(FenValidation.parse("4k3/8/8/8/8/8/8/4K3 w - - 1+2 0 1", ChessVariant.THREE_CHECK))
        assertNull(FenValidation.parse("4k3/8/8/8/8/8/8/4K3 w - - 1+5 0 1", ChessVariant.THREE_CHECK))
        assertNull(PgnParser.parsePgn("[FEN \"not a fen\"]\n\n*", strict = true))
        assertNull(PgnParser.parsePgn("[Variant \"Chess960\"]\n\n1. e4 *", strict = true))
    }

    @Test fun checkAndMateSuffixesAreKeptOnCastlesAndDrops() {
        val castlePosition = ChessBoardEngine.fromFen("5k2/8/8/8/8/8/8/4K2R w K - 0 1")
        val castle = ChessBoardEngine.generateLegalMoves(castlePosition).first { it.isCastle }
        assertEquals("O-O+", ChessBoardEngine.moveToSan(castlePosition, castle))
        assertEquals("Castles kingside check", ChessBoardEngine.sanToSpoken("O-O+"))
        assertEquals(castle, PgnParser.resolveMoveToken(castlePosition, "O-O+"))

        val dropPosition = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/K7[RP] w - - 0 1", ChessVariant.CRAZYHOUSE)
        val rookDrop = ChessBoardEngine.generateLegalMoves(dropPosition).first { it.uci == "R@e7" }
        assertEquals("R@e7+", ChessBoardEngine.moveToSan(dropPosition, rookDrop))
        assertEquals(rookDrop, PgnParser.resolveMoveToken(dropPosition, "R@e7+"))
        val pawnDrop = ChessBoardEngine.generateLegalMoves(dropPosition).first { it.uci == "P@d7" }
        assertEquals("P@d7+", ChessBoardEngine.moveToSan(dropPosition, pawnDrop))
        assertEquals(pawnDrop, PgnParser.resolveMoveToken(dropPosition, "@d7+"))
    }

    @Test fun invalidAndAmbiguousMovesAreNotGuessed() {
        val pos = ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1")
        assertNull(PgnParser.resolveMoveToken(pos, "Nd2"))
        assertEquals("b1d2", PgnParser.resolveMoveToken(pos, "Nbd2")?.uci)
        assertEquals("f1d2", PgnParser.resolveMoveToken(pos, "Nfd2")?.uci)
        assertEquals("b1d2", PgnParser.resolveMoveToken(pos, "Nb1-d2")?.uci)
        assertEquals("e2e4", PgnParser.resolveMoveToken(ChessBoardEngine.initialPosition(), "e2-e4")?.uci)
        assertNull(PgnParser.resolveMoveToken(pos, "N!bd2"))
        assertNull(PgnParser.resolveMoveToken(pos, "Nxbd2"))
        assertNull(PgnParser.parsePgn("1. e4 e5 * 2. Nf3", strict = true))
        assertNull(Square.fromAlgebraic("e4extra"))
        assertNull(ChessMove.fromUci("e2e4junk"))
        assertNull(ChessMove.fromUci("e7e8z"))
        assertNull(ChessMove.fromUci("K@e4"))
    }

    @Test fun enPassantRequiresAnEnemyPawnAndAnEmptyTarget() {
        fun ep(fen: String) = ChessBoardEngine.generateLegalMoves(ChessBoardEngine.fromFen(fen)).any { it.isEnPassant }
        assertTrue(ep("4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"))
        assertFalse(ep("4k3/8/8/4P3/8/8/8/4K3 w - d6 0 1"))
        assertFalse(ep("4k3/8/3N4/3pP3/8/8/8/4K3 w - d6 0 1"))
        assertFalse(ep("4k3/8/8/3rP3/8/8/8/4K3 w - d6 0 1"))
        // A pawn blocking the double-pushed pawn's starting square invalidates the FEN right.
        assertFalse(ep("4k3/3p4/8/3pP3/8/8/8/4K3 w - d6 0 1"))
        // Horde pawns may start on rank one and can be captured en passant on rank two.
        val hordeFen = "4k3/8/8/8/8/1pP5/8/8 b - c2 0 1"
        val horde = FenValidation.parse(hordeFen, ChessVariant.HORDE)!!
        assertTrue(ChessBoardEngine.generateLegalMoves(horde).any { it.isEnPassant && it.uci == "b3c2" })
    }

    @Test fun positionEqualityIncludesClocksAndVariantCompleteness() {
        val start = ChessBoardEngine.initialPosition()
        assertNotEquals(start, start.copy(halfMoveClock = 1))
        assertNotEquals(start, start.copy(fullMoveNumber = 2))
        assertNotEquals(start, start.copy(externalStateComplete = false))
        assertEquals(start.hashCode(), start.copy(board = start.board.copyOf()).hashCode())
    }

    @Test fun legalSanRoundTripsAcrossPositions() {
        val fens = listOf(ChessBoardEngine.STANDARD_START_FEN,
            "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3",
            "4k3/P7/8/3pP3/8/8/8/4K2R w K d6 0 1",
            "4k3/8/8/8/8/8/8/1N2KN2 w - - 0 1")
        for (fen in fens) {
            val pos = ChessBoardEngine.fromFen(fen)
            for (move in ChessBoardEngine.generateLegalMoves(pos)) {
                val san = ChessBoardEngine.moveToSan(pos, move)
                assertEquals("$fen $san", move, PgnParser.resolveMoveToken(pos, san))
            }
        }
    }
    @Test fun variantMovesAlsoRoundTripThroughSan() {
        val positions = listOf(
            ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/2K2R2 w K - 0 1", ChessVariant.CHESS960),
            ChessBoardEngine.fromFen("4k3/8/8/8/8/8/8/K7[RPn] w - - 0 1", ChessVariant.CRAZYHOUSE),
            ChessBoardEngine.fromFen("4k3/P7/8/8/8/8/8/4K3 w - - 0 1", ChessVariant.ANTICHESS)
        )
        for (pos in positions) for (move in ChessBoardEngine.generateLegalMoves(pos)) {
            val san = ChessBoardEngine.moveToSan(pos, move)
            assertEquals("${pos.variant} ${pos.toFen()} $san", move, PgnParser.resolveMoveToken(pos, san))
        }
    }

}
