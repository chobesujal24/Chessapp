package com.example.chess

/** Gesture used to temporarily conceal or reveal all engine assistance overlays. */
enum class ConcealTrigger(val id: String, val label: String) {
    OFF("off", "Off"),
    DOUBLE_TAP("double_tap", "Double-tap pill"),
    LONG_PRESS("long_press", "Hold 1s pill");

    companion object {
        fun fromId(raw: String?): ConcealTrigger =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: DOUBLE_TAP
    }
}

/**
 * Upstream A.C.A.S. v2.6 hint-filtering helpers:
 * - Only Own Turn (hide arrows while waiting for opponent's move)
 * - Moves On Demand (show only arrows starting from the currently selected/tapped piece)
 * - Only Suggest Piece (handled visually by highlighting the source square only)
 * - Concealment (instant hide without altering saved settings)
 * - Move Delay presets (0s / 0.5s / 1s / 2s / 3s)
 */
object HintFilters {

    val MOVE_DELAY_PRESETS_MS: List<Pair<Int, String>> = listOf(
        0 to "Instant",
        500 to "0.5s",
        1000 to "1s",
        2000 to "2s",
        3000 to "3s"
    )

    /**
     * Filters [evaluation] for visual arrow display according to [onlyOwnTurn],
     * [movesOnDemand], [selectedSquare], and [concealed]/[delayPending].
     * Returns `null` when arrows should be suppressed entirely.
     */
    fun filterForDisplay(
        evaluation: EngineEvaluation?,
        sideToMove: PieceColor,
        playerColor: PieceColor?,
        onlyOwnTurn: Boolean,
        movesOnDemand: Boolean,
        selectedSquare: Square?,
        concealed: Boolean,
        delayPending: Boolean
    ): EngineEvaluation? {
        if (evaluation == null || concealed || delayPending) return null
        if (onlyOwnTurn && playerColor != null && sideToMove != playerColor) {
            return null
        }
        if (!movesOnDemand) return evaluation
        val selAlg = selectedSquare?.algebraic ?: return evaluation.copy(
            pvLines = emptyList(),
            maiaPredictionUci = null,
            maiaPredictionSan = null,
            maiaPredictionSpoken = null,
            opponentReplyUci = null,
            opponentReplySan = null,
            premoveUci = null,
            premoveSan = null,
            premoveSpoken = null,
            premoveIsSafe = false,
            premoveConfidence = 0f,
            premoveReason = ""
        )
        val filteredPv = evaluation.pvLines.filter { pv ->
            pv.movesUci.firstOrNull()?.startsWith(selAlg, ignoreCase = true) == true
        }
        val maiaMatches = evaluation.maiaPredictionUci?.startsWith(selAlg, ignoreCase = true) == true
        return evaluation.copy(
            pvLines = filteredPv,
            maiaPredictionUci = if (maiaMatches) evaluation.maiaPredictionUci else null,
            maiaPredictionSan = if (maiaMatches) evaluation.maiaPredictionSan else null,
            maiaPredictionSpoken = if (maiaMatches) evaluation.maiaPredictionSpoken else null,
            opponentReplyUci = null,
            opponentReplySan = null,
            premoveUci = null,
            premoveSan = null,
            premoveSpoken = null,
            premoveIsSafe = false,
            premoveConfidence = 0f,
            premoveReason = ""
        )
    }

    /** Returns the same position with its side-to-move flipped (and en passant cleared for legality). */
    fun flipSideToMove(pos: ChessPosition): ChessPosition =
        pos.copy(sideToMove = pos.sideToMove.opposite(), enPassantSquare = null)

    /**
     * Flips [pos]'s side-to-move only when the resulting position is legal to evaluate
     * (never leaves the new non-moving side's king in check, preventing Stockfish JNI aborts).
     * Returns `null` if flipping would create an illegal position.
     */
    fun flipSideToMoveSafely(pos: ChessPosition): ChessPosition? {
        if (pos.variant != ChessVariant.ANTICHESS &&
            ChessBoardEngine.isKingInCheck(pos, pos.sideToMove)
        ) {
            return null
        }
        val flipped = flipSideToMove(pos)
        if (pos.variant == ChessVariant.STANDARD || pos.variant == ChessVariant.CHESS960) {
            if (!FenValidation.isSafeForStockfish(flipped)) return null
        }
        return flipped
    }
}
