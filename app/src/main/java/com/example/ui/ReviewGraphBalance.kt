package com.example.ui

/** Win percentages must be both stable and close to equal throughout the game. */
internal fun isBalancedReview(initial: Double?, afterMoves: List<Double>): Boolean {
    if (initial == null || afterMoves.size < 4) return false
    val values = listOf(initial) + afterMoves
    if (values.any { !it.isFinite() || it !in 40.0..60.0 }) return false
    return values.maxOrNull()!! - values.minOrNull()!! < 12.0
}
