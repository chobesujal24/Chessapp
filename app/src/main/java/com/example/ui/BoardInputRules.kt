package com.example.ui

import com.example.chess.PieceColor

/** Analysis can move either side on its turn. In bot games only the player can drag. */
internal fun canDragBoardPiece(pieceColor: PieceColor?, sideToMove: PieceColor, playerColor: PieceColor?): Boolean =
    pieceColor != null && pieceColor == (playerColor ?: sideToMove)

/** A queued premove has not moved yet; its eventual execution should still animate. */
internal fun suppressSlideAfterDrag(sideToMove: PieceColor, playerColor: PieceColor?): Boolean =
    playerColor == null || sideToMove == playerColor
