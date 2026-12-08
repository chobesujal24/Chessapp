package com.example.chess

/** Never combine scores from different depths or treat bounded UCI scores as exact. */
internal class UciPvTracker(private val targetLines: Int) {
    private val depths = sortedMapOf<Int, MutableMap<Int, ParsedUciInfo>>()

    fun accept(raw: String, parsed: ParsedUciInfo): Boolean {
        if (BOUNDED.containsMatchIn(raw)) return false
        depths.getOrPut(parsed.depth) { mutableMapOf() }[parsed.rank] = parsed
        while (depths.size > 12) depths.remove(depths.firstKey())
        return true
    }

    fun snapshot(bestMove: String? = null): UciStreamSnapshot? {
        val candidates = depths.entries.toList().asReversed().mapNotNull { (depth, lines) ->
            val first = lines[1] ?: return@mapNotNull null
            if (bestMove != null && !first.pvLine.movesUci.firstOrNull().equals(bestMove, ignoreCase = true)) return@mapNotNull null
            val sorted = lines.values.sortedBy { it.rank }
            val consecutive = sorted.takeWhileIndexed { index, p -> p.rank == index + 1 }
            if (consecutive.isEmpty()) return@mapNotNull null
            UciStreamSnapshot(depth, consecutive.maxOf { it.nodes }, consecutive.map { it.pvLine }, bestMove != null)
        }
        return candidates.firstOrNull { it.pvLines.size >= targetLines } ?: candidates.firstOrNull()
    }

    /**
     * Resolves the final snapshot when Stockfish emits `bestmove`.
     *
     * Prefers the deepest completed exact depth whose principal variation starts with [bestMove].
     * When a short `movetime` cutoff fires mid-iteration right after an aspiration fail-high
     * (`lowerbound`) on a new move, no completed exact depth may lead with [bestMove]; in that
     * case fall back to the deepest completed exact depth already recorded instead of discarding
     * the entire search and making the engine look unavailable.
     */
    fun finalSnapshot(bestMove: String): UciStreamSnapshot? =
        snapshot(bestMove) ?: snapshot(null)?.copy(isFinal = true)

    private companion object {
        // One compiled pattern for the life of the class: UCI emits these on every
        // info line and recompiling per line was measurable on long searches.
        private val BOUNDED = Regex("\\b(?:lowerbound|upperbound)\\b")
    }
}

private inline fun <T> List<T>.takeWhileIndexed(predicate: (Int, T) -> Boolean): List<T> {
    var end = 0
    while (end < size && predicate(end, this[end])) end++
    return subList(0, end)
}
