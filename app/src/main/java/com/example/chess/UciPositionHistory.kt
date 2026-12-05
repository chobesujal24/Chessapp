package com.example.chess

/** Reconstruct only a contiguous legal suffix; never invent moves when observations are missing. */
internal data class UciPositionHistory(val rootFen: String, val moves: List<String>) {
    companion object {
        fun from(current: ChessPosition, history: List<ChessPosition>): UciPositionHistory {
            var next = current
            val reverseMoves = mutableListOf<String>()
            for (previous in history.asReversed()) {
                if (previous.variant != current.variant || !previous.externalStateComplete) break
                val move = ChessBoardEngine.generateLegalMoves(previous).firstOrNull {
                    ChessBoardEngine.applyMoveUnchecked(previous, it).toFen() == next.toFen()
                } ?: break
                reverseMoves.add(move.uci)
                next = previous
            }
            return UciPositionHistory(next.toFen(), reverseMoves.asReversed())
        }
    }
}
