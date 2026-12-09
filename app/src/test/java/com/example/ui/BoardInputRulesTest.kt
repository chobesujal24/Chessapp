package com.example.ui

import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.PieceType
import com.example.chess.Square
import org.junit.Assert.assertEquals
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

    @Test fun boardOffsetMappingHonorsFlippedOrientation() {
        assertEquals(Square(0, 7), boardOffsetToSquare(1f, 1f, 10f, flipped = false))
        assertEquals(Square(7, 0), boardOffsetToSquare(1f, 1f, 10f, flipped = true))
        // Off-board offsets clamp to the nearest edge square: far right + above the board is h8
        // when White is at the bottom (the previous expectation, Square(7, 0) = h1, contradicted
        // the mapping used by the first assertion).
        assertEquals(Square(7, 7), boardOffsetToSquare(999f, -20f, 10f, flipped = false))
        assertEquals(Square(0, 0), boardOffsetToSquare(999f, -20f, 10f, flipped = true))
        assertEquals(Square(4, 3), boardOffsetToSquare(45f, 45f, 10f, flipped = false))
        assertEquals(Square(3, 4), boardOffsetToSquare(45f, 45f, 10f, flipped = true))
    }

    @Test fun dragPicksUpTheTouchDownSquareNotTheSlopSquare() {
        // Touch down near the top edge of e2 (white at bottom, 10 px squares), slop crosses into e3.
        val origin = dragOriginSquare(downX = 45f, downY = 60.5f, slopX = 45f, slopY = 59f, squareSize = 10f, flipped = false)
        assertEquals(Square(4, 1), origin)
        assertEquals(Square(4, 2), boardOffsetToSquare(45f, 59f, 10f, flipped = false))
        // Without a recorded down point, fall back to the slop position.
        assertEquals(Square(4, 2), dragOriginSquare(null, null, 45f, 59f, 10f, flipped = false))
        assertEquals(Square(4, 2), dragOriginSquare(45f, null, 45f, 59f, 10f, flipped = false))
        // Flipped board: the same screen point is the mirrored square.
        assertEquals(Square(3, 6), dragOriginSquare(45f, 60.5f, 45f, 59f, 10f, flipped = true))
    }

    @Test fun premoveDragSurvivesOpponentReplyButNotFlipOrCapture() {
        val knight = Piece(PieceColor.WHITE, PieceType.KNIGHT)
        assertTrue(keepDragAcrossPositionChange(flippedChanged = false, draggedPiece = knight, pieceOnOrigin = knight))
        assertFalse(keepDragAcrossPositionChange(flippedChanged = true, draggedPiece = knight, pieceOnOrigin = knight))
        assertFalse(keepDragAcrossPositionChange(false, knight, Piece(PieceColor.BLACK, PieceType.BISHOP)))
        assertFalse(keepDragAcrossPositionChange(false, knight, null))
        assertFalse(keepDragAcrossPositionChange(false, null, null))
    }
}
