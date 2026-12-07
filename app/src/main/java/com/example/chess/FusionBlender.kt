package com.example.chess

import kotlin.math.abs

/** Ranked legal move candidate predicted by a Neural Maia model. */
data class MaiaMoveCandidate(
    val uci: String,
    val san: String,
    val probability: Float
)

/**
 * Blends Stockfish MultiPV tactical safety with Neural Maia human move probabilities
 * (inspired by upstream A.C.A.S. Fusion mode).
 *
 * Strategy:
 * 1. Keep every Stockfish candidate line within [maxCpLoss] centipawns of the top engine
 *    move from [sideToMove]'s perspective.
 * 2. Never allow a move that walks into a forced opponent mate when a non-losing move exists,
 *    and never downgrade a forced mate for [sideToMove] to a non-mating move.
 * 3. Re-rank those tactically safe candidates by their Maia probability (descending),
 *    tie-breaking by Stockfish mover score.
 * 4. If Maia provides no match among the safe candidates, fall back to the unmodified
 *    Stockfish lines so forced tactics are never degraded.
 */
object FusionBlender {

    const val DEFAULT_MAX_CP_LOSS = 50
    val MAX_CP_LOSS_PRESETS = listOf(25, 50, 100, 150)

    fun blend(
        sideToMove: PieceColor,
        engineLines: List<PvLine>,
        maiaCandidates: List<MaiaMoveCandidate>,
        maxCpLoss: Int = DEFAULT_MAX_CP_LOSS,
        modelLabel: String = "Maia"
    ): List<PvLine> {
        if (engineLines.isEmpty() || maiaCandidates.isEmpty()) return engineLines
        val clampedTolerance = maxCpLoss.coerceIn(10, 300)
        val probByUci = HashMap<String, Float>(maiaCandidates.size * 2)
        for (cand in maiaCandidates) {
            val key = cand.uci.lowercase()
            val p = cand.probability.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: continue
            val prev = probByUci[key]
            if (prev == null || p > prev) probByUci[key] = p
        }
        if (probByUci.isEmpty()) return engineLines

        val topLine = engineLines.maxByOrNull { moverSortScore(it, sideToMove) } ?: return engineLines
        val topMoverMate = moverMate(topLine, sideToMove)
        val topMoverCp = moverCp(topLine, sideToMove)

        val safe = mutableListOf<PvLine>()
        val unsafe = mutableListOf<PvLine>()
        for (line in engineLines) {
            val lineMoverMate = moverMate(line, sideToMove)
            val isSafe = when {
                // Best move forces mate for side-to-move: only accept other forced mates for us.
                topMoverMate != null && topMoverMate > 0 ->
                    lineMoverMate != null && lineMoverMate > 0
                // Best move avoids getting mated: reject moves that walk into forced mate.
                topMoverMate == null && lineMoverMate != null && lineMoverMate < 0 -> false
                // Both sides getting mated: accept only moves that survive at least as long (-1 ply tolerance).
                topMoverMate != null && topMoverMate < 0 ->
                    lineMoverMate == null || lineMoverMate > 0 || abs(lineMoverMate) >= abs(topMoverMate) - 1
                // Normal centipawn comparison from side-to-move perspective.
                else -> (topMoverCp - moverCp(line, sideToMove)) <= clampedTolerance
            }
            if (isSafe) safe.add(line) else unsafe.add(line)
        }

        val anySafeMatched = safe.any { line ->
            val uci = line.movesUci.firstOrNull()?.lowercase() ?: return@any false
            probByUci.containsKey(uci)
        }
        if (!anySafeMatched) return engineLines

        val rankedSafe = safe.sortedWith(
            compareByDescending<PvLine> { line ->
                val uci = line.movesUci.firstOrNull()?.lowercase().orEmpty()
                probByUci[uci] ?: -1f
            }.thenByDescending { moverSortScore(it, sideToMove) }
        )

        val rankedUnsafe = unsafe.sortedByDescending { moverSortScore(it, sideToMove) }
        val fusionLabel = "Fusion ($modelLabel + SF)"
        return (rankedSafe + rankedUnsafe).mapIndexed { idx, line ->
            val uci = line.movesUci.firstOrNull()?.lowercase().orEmpty()
            val matchedProb = probByUci[uci]
            line.copy(
                rank = idx + 1,
                policyProbability = matchedProb,
                isFusionLine = idx < rankedSafe.size && matchedProb != null,
                sourceEngine = if (idx < rankedSafe.size && matchedProb != null) fusionLabel else line.sourceEngine
            )
        }
    }

    private fun moverCp(line: PvLine, sideToMove: PieceColor): Int =
        if (sideToMove == PieceColor.WHITE) line.scoreCp else -line.scoreCp

    /** Positive = forced mate for [sideToMove], negative = forced mate against [sideToMove]. */
    private fun moverMate(line: PvLine, sideToMove: PieceColor): Int? {
        val m = line.mateIn ?: return null
        if (m == 0) {
            val whiteWins = line.scoreCp > 0
            val moverWins = (sideToMove == PieceColor.WHITE && whiteWins) ||
                (sideToMove == PieceColor.BLACK && !whiteWins)
            return if (line.scoreCp == 0) null else if (moverWins) 1 else -1
        }
        return if (sideToMove == PieceColor.WHITE) m else -m
    }

    private fun moverSortScore(line: PvLine, sideToMove: PieceColor): Int {
        val mate = moverMate(line, sideToMove)
        if (mate != null) {
            return if (mate > 0) 100_000 - mate.coerceAtMost(999)
            else -100_000 + abs(mate).coerceAtMost(999)
        }
        return moverCp(line, sideToMove)
    }
}
