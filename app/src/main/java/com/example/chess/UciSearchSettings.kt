package com.example.chess

/** Depth 0 means no explicit depth limit; a time budget still applies. */
internal object UciSearchSettings {
    fun depthLimit(depth: Int): Int? = if (depth <= 0) null else depth.coerceIn(1, 128)

    fun goCommand(depth: Int, moveTimeMs: Int): String = buildString {
        append("go movetime ").append(moveTimeMs.coerceIn(150, 15_000))
        depthLimit(depth)?.let { append(" depth ").append(it) }
    }
}
