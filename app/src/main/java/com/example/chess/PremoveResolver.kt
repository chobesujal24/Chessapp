package com.example.chess

/** Resolve a queued intent only against the legal moves in the position after the opponent moves. */
internal fun resolveQueuedPremove(queued: ChessMove, legalMoves: List<ChessMove>): ChessMove? =
    legalMoves.firstOrNull {
        it.from == queued.from &&
            (it.to == queued.to || (it.chess960Castle && it.castleRookFromFile == queued.to.file &&
                it.from.rank == queued.to.rank)) &&
            it.dropPiece == queued.dropPiece &&
            (it.promotion == queued.promotion || (queued.promotion == null && it.promotion == PieceType.QUEEN))
    }

/** An own-piece tap changes selection, except for Chess960 king-to-rook castling. */
internal fun shouldQueuePremoveOnTap(position: ChessPosition, selected: Square, target: Square, player: PieceColor): Boolean {
    if (selected == target) return false
    val selectedPiece = position.pieceAt(selected)
    if (selectedPiece?.color != player) return false
    val tapped = position.pieceAt(target)
    val castleOnRook = position.variant == ChessVariant.CHESS960 && selectedPiece.type == PieceType.KING &&
        tapped?.type == PieceType.ROOK && tapped.color == player && selected.rank == target.rank
    return tapped?.color != player || castleOnRook
}
