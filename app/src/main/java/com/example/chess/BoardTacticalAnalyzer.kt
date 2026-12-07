package com.example.chess

enum class PieceSafetyState {
    /** Friendly piece attacked and undefended (or attacked by a strictly cheaper enemy piece). */
    HANGING_FRIENDLY,
    /** Enemy piece geometrically attacked and undefended; pins may prevent capture. */
    HANGING_ENEMY,
    /** Enemy piece attacked by a cheaper friendly piece; not a full exchange analysis. */
    WINNING_CAPTURE
}

data class HangingPieceMarker(
    val square: Square,
    val color: PieceColor,
    val type: PieceType,
    val state: PieceSafetyState,
    val label: String
)

data class LiveMoveFeedback(
    val moveUci: String,
    val moveSan: String,
    val targetSquare: Square,
    val quality: MoveQuality,
    val cpLoss: Int
)

/**
 * Pure-Kotlin tactical board diagnostics for upstream A.C.A.S. v2.6 visual feedback:
 * - Hanging / capturable piece markers (own vulnerable pieces & enemy loose pieces)
 * - Instant live move feedback badges comparing pre- and post-move Stockfish evaluations
 */
object BoardTacticalAnalyzer {

    private fun pieceValue(type: PieceType): Int = when (type) {
        PieceType.PAWN -> 1
        PieceType.KNIGHT -> 3
        PieceType.BISHOP -> 3
        PieceType.ROOK -> 5
        PieceType.QUEEN -> 9
        PieceType.KING -> 100
    }

    /**
     * Scans non-king pieces on [pos] and flags pieces that are either:
     * 1. Attacked with zero defenders (`attackers > 0 && defenders == 0`), or
     * 2. Attacked by a strictly lower-value opposing piece (e.g. pawn threatening knight/queen).
     */
    fun findHangingPieces(pos: ChessPosition, viewerColor: PieceColor): List<HangingPieceMarker> {
        val result = mutableListOf<HangingPieceMarker>()
        for (idx in 0 until 64) {
            val piece = pos.board[idx] ?: continue
            if (piece.type == PieceType.KING) continue
            val sq = Square(idx % 8, idx / 8)
            val enemyColor = piece.color.opposite()
            val attackers = ChessBoardEngine.countAttackers(pos, sq, enemyColor)
            if (attackers <= 0) continue

            val defenders = ChessBoardEngine.countAttackers(pos, sq, piece.color)
            val cheapestAttacker = cheapestAttackerValue(pos, sq, enemyColor)
            val myVal = pieceValue(piece.type)

            val isUndefended = defenders == 0
            val isUndervaluedAttack = cheapestAttacker < myVal

            if (!isUndefended && !isUndervaluedAttack) continue

            val isFriendly = piece.color == viewerColor
            val state = when {
                isFriendly -> PieceSafetyState.HANGING_FRIENDLY
                isUndefended -> PieceSafetyState.HANGING_ENEMY
                else -> PieceSafetyState.WINNING_CAPTURE
            }
            val label = when (state) {
                PieceSafetyState.HANGING_FRIENDLY -> "!"
                PieceSafetyState.HANGING_ENEMY -> "×"
                PieceSafetyState.WINNING_CAPTURE -> "+"
            }
            result.add(HangingPieceMarker(sq, piece.color, piece.type, state, label))
        }
        return result
    }

    private fun cheapestAttackerValue(pos: ChessPosition, target: Square, byColor: PieceColor): Int {
        var best = Int.MAX_VALUE
        // Temporarily query pseudo-attack geometry by testing each enemy piece type reaching `target`
        val f = target.file
        val r = target.rank

        // Pawns
        val pawnRank = if (byColor == PieceColor.WHITE) r - 1 else r + 1
        if (pawnRank in 0..7) {
            if (f > 0 && pos.board[pawnRank * 8 + (f - 1)] == Piece(byColor, PieceType.PAWN)) return 1
            if (f < 7 && pos.board[pawnRank * 8 + (f + 1)] == Piece(byColor, PieceType.PAWN)) return 1
        }
        // Knights
        val kn = arrayOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
        for ((df, dr) in kn) {
            val nf = f + df; val nr = r + dr
            if (nf in 0..7 && nr in 0..7 && pos.board[nr * 8 + nf] == Piece(byColor, PieceType.KNIGHT)) {
                return 3
            }
        }
        // Bishops / Queens on diagonals
        val diag = arrayOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        for ((df, dr) in diag) {
            var nf = f + df; var nr = r + dr
            while (nf in 0..7 && nr in 0..7) {
                val p = pos.board[nr * 8 + nf]
                if (p != null) {
                    if (p.color == byColor) {
                        if (p.type == PieceType.BISHOP) return 3
                        if (p.type == PieceType.QUEEN && 9 < best) best = 9
                    }
                    break
                }
                nf += df; nr += dr
            }
        }
        // Rooks / Queens on orthogonals
        val ortho = arrayOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        for ((df, dr) in ortho) {
            var nf = f + df; var nr = r + dr
            while (nf in 0..7 && nr in 0..7) {
                val p = pos.board[nr * 8 + nf]
                if (p != null) {
                    if (p.color == byColor) {
                        if (p.type == PieceType.ROOK && 5 < best) best = 5
                        if (p.type == PieceType.QUEEN && 9 < best) best = 9
                    }
                    break
                }
                nf += df; nr += dr
            }
        }
        // Adjacent King
        for (df in -1..1) {
            for (dr in -1..1) {
                if (df == 0 && dr == 0) continue
                val nf = f + df; val nr = r + dr
                if (nf in 0..7 && nr in 0..7 && pos.board[nr * 8 + nf] == Piece(byColor, PieceType.KING)) {
                    if (100 < best) best = 100
                }
            }
        }
        return best
    }

    /**
     * Classifies the move just played (`moverColor`) by comparing the previous position evaluation
     * (`prevEval`) against the resulting position evaluation (`currEval`).
     * Requires both evaluations to come from an engine with `depth > 0` (not pure policy-only).
     */
    fun classifyLiveMove(
        moverColor: PieceColor,
        prevEval: EngineEvaluation?,
        currEval: EngineEvaluation?,
        playedMoveUci: String?
    ): Pair<MoveQuality, Int>? {
        if (prevEval == null || currEval == null) return null
        if (prevEval.isMaiaPrimary || currEval.isMaiaPrimary) return null
        if (prevEval.depth <= 0 || currEval.depth <= 0) return null
        // Mixing scores from unrelated engines creates misleading move badges.
        if (prevEval.activeEngineNames.isNotEmpty() && currEval.activeEngineNames.isNotEmpty() &&
            prevEval.activeEngineNames != currEval.activeEngineNames &&
            currEval.activeEngineNames != listOf("Local rules")) return null

        val sign = if (moverColor == PieceColor.WHITE) 1 else -1
        val prevBestUci = prevEval.pvLines.firstOrNull()?.movesUci?.firstOrNull()
        if (!playedMoveUci.isNullOrBlank() && prevBestUci != null &&
            playedMoveUci.equals(prevBestUci, ignoreCase = true)
        ) {
            return MoveQuality.BEST to 0
        }

        val beforeScore = normalizedMoverScore(prevEval.scoreCpWhite, prevEval.mateIn, sign)
        val afterScore = normalizedMoverScore(currEval.scoreCpWhite, currEval.mateIn, sign)
        val loss = (beforeScore - afterScore).coerceAtLeast(0)

        // Allow big mate misses to classify decisively
        val quality = when {
            loss <= 15 -> MoveQuality.BEST
            loss <= 40 -> MoveQuality.EXCELLENT
            loss <= 90 -> MoveQuality.GOOD
            loss <= 175 -> MoveQuality.INACCURACY
            loss <= 320 -> MoveQuality.MISTAKE
            else -> MoveQuality.BLUNDER
        }
        return quality to loss
    }

    private fun normalizedMoverScore(scoreCpWhite: Int, mateIn: Int?, sign: Int): Int {
        if (mateIn != null) {
            // Terminal checkmate is represented as mateIn == 0; the sign comes
            // from the white-centric terminal score rather than from zero.
            if (mateIn == 0) return if (scoreCpWhite * sign > 0) 10_000 else -10_000
            val moverMate = mateIn.toLong() * sign
            val distance = kotlin.math.abs(moverMate).coerceAtMost(999L).toInt()
            return if (moverMate > 0) 10_000 - distance * 10 else -10_000 + distance * 10
        }
        return (scoreCpWhite * sign).coerceIn(-1500, 1500)
    }
}
