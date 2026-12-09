package com.example.ui

import com.example.chess.Piece
import com.example.chess.PieceColor
import com.example.chess.Square

/** Analysis can move either side on its turn. In bot games only the player can drag. */
internal fun canDragBoardPiece(pieceColor: PieceColor?, sideToMove: PieceColor, playerColor: PieceColor?): Boolean =
    pieceColor != null && pieceColor == (playerColor ?: sideToMove)

/** A queued premove has not moved yet; its eventual execution should still animate. */
internal fun suppressSlideAfterDrag(sideToMove: PieceColor, playerColor: PieceColor?): Boolean =
    playerColor == null || sideToMove == playerColor

/**
 * Screen offset to square, clamped to the board. Shared by the board canvas so the mapping has a
 * single source of truth and can be unit-tested without a device.
 */
internal fun boardOffsetToSquare(x: Float, y: Float, squareSize: Float, flipped: Boolean): Square {
    val col = (x / squareSize).toInt().coerceIn(0, 7)
    val row = (y / squareSize).toInt().coerceIn(0, 7)
    val file = if (flipped) 7 - col else col
    val rank = if (flipped) row else 7 - row
    return Square(file, rank)
}

/**
 * The square a drag picks up. Drag detection fires only after touch slop, by which time the
 * finger may already be over a neighbouring square, so the original touch-down point wins.
 */
internal fun dragOriginSquare(
    downX: Float?,
    downY: Float?,
    slopX: Float,
    slopY: Float,
    squareSize: Float,
    flipped: Boolean
): Square = if (downX != null && downY != null) {
    boardOffsetToSquare(downX, downY, squareSize, flipped)
} else {
    boardOffsetToSquare(slopX, slopY, squareSize, flipped)
}

/**
 * Keeps an in-progress drag (typically a premove) alive when the position changes underneath it,
 * for example when the opponent replies mid-drag. The drag is dropped when the board flips or the
 * dragged piece is no longer on its origin square.
 */
internal fun keepDragAcrossPositionChange(flippedChanged: Boolean, draggedPiece: Piece?, pieceOnOrigin: Piece?): Boolean =
    !flippedChanged && draggedPiece != null && draggedPiece == pieceOnOrigin
