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

    @Test fun acceptsRookFileCastlingAndPromotedMarker() {
        assertNull(validateEditorFen("8/8/8/8/8/8/8/8 w AHah - 0 1"))
        assertNull(validateEditorFen("8/8/8/8/8/8/8/P~7 w - - 0 1"))
    }
}
