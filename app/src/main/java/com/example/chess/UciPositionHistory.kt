package com.example.chess

/** Reconstruct only a contiguous legal suffix; never invent moves when observations are missing. */
internal data class UciPositionHistory(val rootFen: String, val moves: List<String>) {
    companion object {
        fun from(current: ChessPosition, history: List<ChessPosition>): UciPositionHistory {
            var next = current
            // The target FEN is fixed for the whole step, so build it once instead of
            // rebuilding it for every candidate move of every previous position.
            var nextFen = next.toFen()
            val reverseMoves = mutableListOf<String>()
            for (previous in history.asReversed()) {
                if (previous.variant != current.variant || !previous.externalStateComplete) break
                val move = ChessBoardEngine.generateLegalMoves(previous)
                    .firstOrNull { ChessBoardEngine.applyMoveUnchecked(previous, it).toFen() == nextFen }
                    ?: break
                reverseMoves.add(move.uci)
                next = previous
                nextFen = previous.toFen()
            }
            return UciPositionHistory(next.toFen(), reverseMoves.asReversed())
        }
    }
}
