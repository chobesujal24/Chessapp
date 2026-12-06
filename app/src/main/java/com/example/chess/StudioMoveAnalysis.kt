package com.example.chess

/** Local, provisional move labels require comparable completed engine results. */
object StudioMoveAnalysis {
    fun classify(before: EngineEvaluation?, after: EngineEvaluation, mover: PieceColor, moveUci: String): MoveQuality? {
        val best = before?.pvLines?.firstOrNull()?.movesUci?.firstOrNull() ?: return null
        val terminal = after.activeEngineNames == listOf("Local rules")
        if (!terminal && (after.activeEngineNames != before.activeEngineNames || after.pvLines.isEmpty())) return null
        val beforeScore = if (mover == PieceColor.WHITE) before.scoreCpWhite else -before.scoreCpWhite
        val afterScore = if (mover == PieceColor.WHITE) after.scoreCpWhite else -after.scoreCpWhite
        if (before.bookHitMoveUci?.equals(moveUci, ignoreCase = true) == true) return MoveQuality.BOOK
        if (best.equals(moveUci, ignoreCase = true)) return MoveQuality.BEST
        return when (afterScore - beforeScore) {
            in -15..Int.MAX_VALUE -> MoveQuality.EXCELLENT
            in -40..-16 -> MoveQuality.GOOD
            in -135..-41 -> MoveQuality.INACCURACY
            in -250..-136 -> MoveQuality.MISTAKE
            else -> MoveQuality.BLUNDER
        }
    }
}
