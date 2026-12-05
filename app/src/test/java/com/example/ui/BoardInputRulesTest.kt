package com.example.ui

import com.example.chess.PieceColor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardInputRulesTest {
    @Test fun analysisCanDragOnlyTheSideToMove() {
        assertTrue(canDragBoardPiece(PieceColor.WHITE, PieceColor.WHITE, null))
        assertFalse(canDragBoardPiece(PieceColor.BLACK, PieceColor.WHITE, null))
        assertFalse(canDragBoardPiece(null, PieceColor.WHITE, null))
    }

    @Test fun botGameCanDragPlayerPiecesForMovesAndPremoves() {
        assertTrue(canDragBoardPiece(PieceColor.WHITE, PieceColor.WHITE, PieceColor.WHITE))
        assertTrue(canDragBoardPiece(PieceColor.WHITE, PieceColor.BLACK, PieceColor.WHITE))
        assertFalse(canDragBoardPiece(PieceColor.BLACK, PieceColor.BLACK, PieceColor.WHITE))
        assertTrue(canDragBoardPiece(PieceColor.BLACK, PieceColor.WHITE, PieceColor.BLACK))
        assertFalse(canDragBoardPiece(PieceColor.WHITE, PieceColor.WHITE, PieceColor.BLACK))
    }

    @Test fun premoveDragDoesNotSuppressEventualSlide() {
        assertFalse(suppressSlideAfterDrag(PieceColor.BLACK, PieceColor.WHITE))
        assertFalse(suppressSlideAfterDrag(PieceColor.WHITE, PieceColor.BLACK))
        assertTrue(suppressSlideAfterDrag(PieceColor.WHITE, PieceColor.WHITE))
        assertTrue(suppressSlideAfterDrag(PieceColor.BLACK, null))
    }
}
