package com.example.ui

/** Retains the last committed evaluation while the next position is still being analysed. */
internal class EvalBarTarget {
    private var lastFresh = 0.5f

    fun target(isFresh: Boolean, current: Float): Float =
        if (isFresh && current.isFinite()) current.coerceIn(0.04f, 0.96f) else lastFresh

    fun commit(isFresh: Boolean, current: Float) {
        if (isFresh && current.isFinite()) lastFresh = current.coerceIn(0.04f, 0.96f)
    }
}
