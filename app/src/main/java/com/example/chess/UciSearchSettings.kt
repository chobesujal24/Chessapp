package com.example.chess

/**
 * UCI search command builder and custom `setoption` sanitizer.
 * - Depth `0` means no explicit depth limit.
 * - Nodes `0` means no explicit node limit (`go nodes N` activates when `> 0`).
 * - Positive nodes replace depth; zero movetime omits an additional time cap.
 */
internal object UciSearchSettings {
    const val MIN_NODES = 1L
    const val MAX_NODES = 50_000_000L

    // These are controlled by the profile and must not override its search settings.
    private val MANAGED_OPTION_NAMES = setOf(
        "multipv", "threads", "hash", "skill level", "uci_limitstrength", "uci_elo", "uci_chess960", "uci_variant"
    )

    private val FORBIDDEN_OPTION_NAMES = setOf(
        "evalfile",
        "evalfilesmall",
        "debug log file",
        "syzygypath"
    )

    fun depthLimit(depth: Int): Int? = if (depth <= 0) null else depth.coerceIn(1, 128)

    fun nodeLimit(nodes: Long): Long? = if (nodes <= 0L) null else nodes.coerceIn(MIN_NODES, MAX_NODES)

    fun goCommand(depth: Int, moveTimeMs: Int, nodes: Long = 0L, searchMoves: List<String> = emptyList()): String = buildString {
        val n = nodeLimit(nodes)
        if (n != null) {
            // As in A.C.A.S standard search, positive nodes replace the depth goal.
            append("go nodes ").append(n)
            if (moveTimeMs > 0) append(" movetime ").append(moveTimeMs.coerceIn(1, 15_000))
        } else if (moveTimeMs > 0) {
            append("go movetime ").append(moveTimeMs.coerceIn(1, 15_000))
            depthLimit(depth)?.let { append(" depth ").append(it) }
        } else {
            // Zero means no additional time cap, not an instant search.
            append("go depth ").append(depthLimit(depth) ?: 100)
        }
        val validMoves = searchMoves.filter { it.matches(Regex("[a-h][1-8][a-h][1-8][qrbn]?")) }.distinct()
        if (validMoves.isNotEmpty()) append(" searchmoves ").append(validMoves.joinToString(" "))
    }

    /**
     * Validates and strips control characters from a user-supplied UCI option before issuing
     * `setoption name <k> value <v>`. Returns null if invalid or disallowed.
     */
    fun sanitizeCustomOption(rawName: String, rawValue: String): Pair<String, String>? {
        val name = rawName.trim()
        val value = rawValue.trim()
        if (name.isEmpty() || value.isEmpty()) return null
        if (name.length > 64 || value.length > 128) return null
        if (name.any { it == '\r' || it == '\n' || it == '\u0000' }) return null
        if (value.any { it == '\r' || it == '\n' || it == '\u0000' }) return null
        if (name.contains(" value ", ignoreCase = true)) return null
        val normalizedName = name.lowercase(java.util.Locale.ROOT)
        if (normalizedName in FORBIDDEN_OPTION_NAMES || normalizedName in MANAGED_OPTION_NAMES) return null
        return name to value
    }

    fun formatNodesPreset(nodes: Long): String = when {
        nodes <= 0L -> "Auto"
        nodes >= 1_000_000L -> "${nodes / 1_000_000L}M"
        nodes >= 1_000L -> "${nodes / 1_000L}k"
        else -> "$nodes"
    }
}
