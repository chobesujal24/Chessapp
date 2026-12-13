package com.example.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Regression tests for the Board Editor's Load-FEN structural validation. */
class EditorFenValidationTest {
    @Test fun acceptsStandardStartpos() {
        assertNull(validateEditorFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"))
    }

    @Test fun acceptsMinimalFieldsAndEpSquare() {
        assertNull(validateEditorFen("4k3/8/8/8/3pP3/8/8/4K3 b - e3 0 9"))
    }

    @Test fun rejectsBlankAndTruncatedInput() {
        assertNotNull(validateEditorFen("   "))
        assertNotNull(validateEditorFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR"))
    }

    @Test fun rejectsWrongRankCount() {
        assertNotNull(validateEditorFen("8/8/8/8/8/8/8 w - - 0 1"))
        assertNotNull(validateEditorFen("8/8/8/8/8/8/8/8/8 w - - 0 1"))
    }

    @Test fun rejectsRankWidthErrors() {
        assertNotNull(validateEditorFen("9/8/8/8/8/8/8/8 w - - 0 1"))
        assertNotNull(validateEditorFen("7/8/8/8/8/8/8/8 w - - 0 1"))
        assertNotNull(validateEditorFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNx w - - 0 1"))
    }

    @Test fun rejectsBadTurnField() {
        assertNotNull(validateEditorFen("8/8/8/8/8/8/8/8 x - - 0 1"))
    }

    @Test fun rejectsBadCastlingAndEpFields() {
        assertNotNull(validateEditorFen("8/8/8/8/8/8/8/8 w KXkq - 0 1"))
        assertNotNull(validateEditorFen("8/8/8/8/8/8/8/8 w - e4 0 1"))
        assertNotNull(validateEditorFen("8/8/8/8/8/8/8/8 w - zz 0 1"))
    }

    @Test fun rejectsInconsistentRightsAndMalformedPromotedMarkers() {
        val board = "r3k2r/8/8/8/8/8/8/R3K2R"
        assertNull(parseEditorFen("4k3/8/8/8/8/8/8/4K3 w K - 0 1"))
        assertNull(parseEditorFen("$board w KK - 0 1"))
        for (rank in listOf("~8", "P~~7", "7~1", "8~")) {
            assertNotNull(validateEditorFen("4k3/8/8/8/8/8/8/$rank w - - 0 1"))
        }
    }

    @Test fun acceptsChess960RookFilesAndPreservesThemOnImport() {
        for (board in listOf("r3k2r/8/8/8/8/8/8/R3K2R", "rk5r/8/8/8/8/8/8/RK5R")) {
            val fen = "$board w AHah - 0 1"
            assertNull(validateEditorFen(fen))
            val parsed = parseEditorFen(fen)!!
            assertEquals(com.example.chess.ChessVariant.CHESS960, parsed.variant)
            assertEquals(fen, parsed.toFen())
            assertEquals(fen, editorPosition(parsed.board, parsed.sideToMove, parsed.castlingRights,
                null, 0, 1).toFen())
        }
        assertNotNull(validateEditorFen("4k3/8/8/8/8/8/8/4K3 w A - 0 1"))
        assertNotNull(validateEditorFen("r3k2r/8/8/8/8/8/8/R3K2R w AA - 0 1"))
    }

    @Test fun promotedMarkersAnnotatePiecesWithoutConsumingSquares() {
        val fen = "4k3/Q~7/8/8/8/8/7q~/4K3 w - - 0 1"
        assertNull(validateEditorFen(fen))
        val parsed = parseEditorFen(fen)!!
        assertEquals(true, parsed.pieceAt(0, 6)!!.promoted)
        assertEquals(true, parsed.pieceAt(7, 1)!!.promoted)
        assertNull(validateEditorFen("8/8/8/8/8/8/8/P~7 w - - 0 1"))
    }

    @Test fun importRoundTripsRightsEnPassantAndCounters() {
        val fen = "r3k2r/8/8/8/3pP3/8/8/R3K2R b KQkq e3 97 49"
        assertEquals(fen, parseEditorFen(fen)!!.toFen())
        val compact = parseEditorFen("4k3/8/8/8/8/8/8/4K3 w")!!
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 0 1", compact.toFen())
        assertNull(parseEditorFen("4k3/8/8/8/8/8/8/4K3 w - e3 0 1"))
    }

    @Test fun rejectsMalformedOrOutOfRangeCounters() {
        val prefix = "4k3/8/8/8/8/8/8/4K3 w - -"
        for (tail in listOf("invalid 1", "-1 1", "32768 1", "0 nope", "0 0", "0 100001", "999999999999 1", "0 1 extra")) {
            assertNotNull(tail, validateEditorFen("$prefix $tail"))
            assertNull(parseEditorFen("$prefix $tail"))
        }
        assertEquals("$prefix 32767 100000", parseEditorFen("$prefix 32767 100000")!!.toFen())
    }

    @Test fun countersStepAcrossFormer999LimitAndClampAtRealBounds() {
        assertEquals(1499, stepEditorCounter(1500, -1, EDITOR_FULLMOVE_RANGE))
        assertEquals(1000, stepEditorCounter(999, 1, EDITOR_FULLMOVE_RANGE))
        assertEquals(32767, stepEditorCounter(32767, 1, EDITOR_HALFMOVE_RANGE))
        assertEquals(0, stepEditorCounter(0, -1, EDITOR_HALFMOVE_RANGE))
        assertEquals(100000, stepEditorCounter(100000, 1, EDITOR_FULLMOVE_RANGE))
        assertEquals(99999, stepEditorCounter(100000, -1, EDITOR_FULLMOVE_RANGE))
    }

    @Test fun enPassantImportRequiresPossiblePreviousPush() {
        assertNotNull(validateEditorFen("4k3/3p4/8/3pP3/8/8/8/4K3 w - d6 0 1"))
        assertNotNull(validateEditorFen("4k3/8/8/4P3/8/8/8/4K3 w - d6 0 1"))
        assertNotNull(validateEditorFen("4k3/8/3N4/3pP3/8/8/8/4K3 w - d6 0 1"))
        val valid = "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1"
        assertEquals(valid, parseEditorFen(valid)!!.toFen())
        // FEN may record a double push even when no opposing pawn can capture.
        assertNotNull(parseEditorFen("4k3/8/8/3p4/8/8/8/4K3 w - d6 0 1"))
    }
}
