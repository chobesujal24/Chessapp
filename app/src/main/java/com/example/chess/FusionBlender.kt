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
 * Two layers live here:
 *
 * 1. **Arrow-mode [blend]** — the original re-ranker used when merging a neural arrow
 *    into an evaluation. Its contract is intentionally the *opposite* of the upstream
 *    Fusion rule: when no Maia match survives the cp-loss gate it falls back to the
 *    unmodified Stockfish lines so an arrow never disappears. Covered by
 *    Tier1FeaturesTest; kept intact.
 * 2. **Fusion α ([blendAlpha] and friends)** — a precise port of the upstream
 *    `blend.js`/`options.js`/`identity.js` engine from github.com/Psyyke/A.C.A.S and
 *    github.com/Hakorr/Fusion (GPL-3.0; see THIRD_PARTY_NOTICES.md). Maia policy is
 *    mandatory, the fallback ranks the plausible Maia pool with personality and
 *    personal variation, and a suggestion is NEVER Stockfish-only. Full upstream
 *    defaults/ranges live in [FusionAlphaOptions].
 *
 * Strategy of the arrow-mode [blend]:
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

    // =====================================================================
    // Fusion α — precise port of upstream blend.js/options.js/identity.js
    // (github.com/Psyyke/A.C.A.S and github.com/Hakorr/Fusion, GPL-3.0).
    // The arrow-mode blend() above keeps its original Stockfish fallback
    // contract; this path follows the upstream rule instead: Maia policy is
    // mandatory and the fallback ranks the plausible Maia pool — a Fusion α
    // suggestion is NEVER Stockfish-only. See THIRD_PARTY_NOTICES.md.
    // =====================================================================

    const val FUSION_ALPHA_LABEL = "Fusion α"

    /** Reason string when no Maia policy covers an allowed legal move. */
    const val FUSION_NO_POLICY_REASON =
        "Maia supplied no valid probability for an allowed legal move"

    /**
     * Upstream-accurate Fusion α blend (port of `blendMoves` in blend.js).
     *
     * Scored candidates that pass Human Plausibility and Tactical Safety are ranked by
     * `log(p)/temperature + style - weight/(1-weight) * loss / scoreWindow`. When no
     * mixed candidate qualifies, the full plausible Maia pool is ranked with the same
     * temperature, personality and seeded personal variation while the Stockfish
     * selection penalty and safety veto are bypassed (`maiaFallback = true` when
     * weight > 0). With no usable policy the result is empty — raw Stockfish is never
     * substituted.
     *
     * @param policy Maia probabilities keyed by lowercase UCI (only moves the policy scored).
     * @param candidates Stockfish root candidates; `cp`/`mate` are side-to-move perspective.
     * @param identitySeed effective seed: `Random Seed` when positive, else the app identity seed.
     * @param fen position used for the sampling salts (first four FEN fields, as upstream).
     * @param sample apply the seeded Randomness/Top P gate (upstream `blendMoves(search, true)`).
     */
    fun blendAlpha(
        options: FusionAlphaOptions,
        legalUci: Set<String>,
        policy: Map<String, Float>,
        candidates: List<FusionCandidate>,
        features: Map<String, FusionMoveFeatures>,
        identitySeed: Int,
        fen: String,
        sample: Boolean = false
    ): FusionBlendResult {
        val opts = options.clamped()
        val personality = fusionPersonality(opts.personality)
        val weight = opts.stockfishWeight / 100.0

        if (policy.isEmpty()) {
            return FusionBlendResult(emptyList(), false, FUSION_NO_POLICY_REASON)
        }
        val humanMoves = legalUci.filter { move ->
            policy[move]?.let { it.isFinite() && it > 0f } == true
        }
        if (humanMoves.isEmpty()) {
            return FusionBlendResult(emptyList(), false, FUSION_NO_POLICY_REASON)
        }

        val mostLikely = humanMoves.maxOf { policy.getValue(it) }
        val threshold = mostLikely * (opts.humanPlausibility / 100.0)
        val plausible = humanMoves.filter { policy.getValue(it) >= threshold }.toSet()
        val evaluated = candidates.filter { it.move in legalUci && candidateScore(it) != null }

        // The factual reference includes Stockfish's best move even when Maia finds
        // that move implausible (upstream comment: a human blunder must not look like
        // it loses 0 cp).
        val root = objectiveRoot(legalUci, candidates)
        val best = root?.let { candidateScore(it) }
        val tolerance = opts.maxCentipawnLoss * personality.tolerance
        val temperature = opts.maiaTemperature / 100.0 * personality.temperature
        val window = opts.scoreWindow.toDouble()
        val personalStyle = FusionIdentity.individualStyle(identitySeed, opts.personalVariation)

        fun rank(cands: List<FusionCandidate>, humanOnly: Boolean): List<FusionRankedMove> {
            val safetyEnabled = weight > 0 && opts.tacticalSafety
            return cands.mapNotNull { candidate ->
                val probability = policy[candidate.move] ?: return@mapNotNull null
                val score = candidateScore(candidate)
                val hasScore = score != null
                val loss = if (best == null || !hasScore) 0.0 else (best - score!!).toDouble()
                val humanScore = kotlin.math.ln(probability.toDouble()) / temperature
                val style = FusionMoveFeaturesCalc.personalityAdjustment(
                    features[candidate.move], personality, opts.personalityStrength, personalStyle
                )
                val penalty = if (humanOnly || best == null) {
                    0.0
                } else {
                    weight / (1 - weight) * loss / window
                }
                val safe = !safetyEnabled || (hasScore && root != null && if (root.mate != null) {
                    candidate.mate == root.mate
                } else {
                    loss <= tolerance
                })
                FusionRankedMove(
                    move = candidate.move,
                    blendScore = humanScore + style - penalty,
                    probability = probability,
                    blendProbability = 0.0,
                    safe = safe,
                    maiaFallback = humanOnly && weight > 0,
                    cp = candidate.cp,
                    mate = candidate.mate,
                    pv = candidate.pv,
                    depth = candidate.depth
                )
            }.filter { humanOnly || it.safe }
                .sortedWith(compareByDescending<FusionRankedMove> { it.blendScore }.thenBy { it.move })
        }

        var ranked = if (weight > 0) {
            rank(evaluated.filter { it.move in plausible }, humanOnly = false)
        } else {
            emptyList()
        }

        if (ranked.isEmpty()) {
            // A valid Maia policy always has a most-likely allowed move. If no mixed
            // candidate qualifies, keep its plausible pool, personality and identity,
            // but remove Stockfish's selection penalty and safety veto. Preserve real
            // scores where available; never label an unsearched move safe or 0 cp.
            val humanCandidates = plausible.map { move ->
                candidates.firstOrNull { it.move == move } ?: FusionCandidate(move = move)
            }
            ranked = rank(humanCandidates, humanOnly = true)
        }
        if (ranked.isEmpty()) {
            return FusionBlendResult(emptyList(), false, FUSION_NO_POLICY_REASON)
        }

        val maximum = ranked.maxOf { it.blendScore }
        var total = 0.0
        for (entry in ranked) total += kotlin.math.exp(entry.blendScore - maximum)
        val output = ranked.map {
            it.copy(blendProbability = kotlin.math.exp(it.blendScore - maximum) / total)
        }.toMutableList()

        if (sample && opts.randomness > 0) {
            val pool = ArrayList<FusionRankedMove>(output.size)
            var cumulative = 0.0
            for (entry in output) {
                pool.add(entry)
                cumulative += entry.blendProbability
                if (cumulative >= opts.topP / 100.0) break
            }
            val position = fen.trim().split(" ").take(4).joinToString(" ")
            val gate = FusionIdentity.seededValue(identitySeed, "sample:gate:$position")
            if (gate < opts.randomness / 100.0) {
                val target = FusionIdentity.seededValue(identitySeed, "sample:choice:$position") * cumulative
                var sum = 0.0
                var chosen: FusionRankedMove? = null
                for (entry in pool) {
                    sum += entry.blendProbability
                    if (sum > target) {
                        chosen = entry
                        break
                    }
                }
                val pick = chosen ?: pool.first()
                output.remove(pick)
                output.add(0, pick)
            }
        }

        return FusionBlendResult(
            ranked = output,
            usedMaiaFallback = output.firstOrNull()?.maiaFallback == true,
            unavailableReason = null
        )
    }

    /** Upstream caps extra Maia wait by the remaining movetime; clock searches add none. */
    fun maiaWaitAfterSearch(maiaWaitMs: Int, moveTimeMs: Int?, elapsedMs: Long, clockLimited: Boolean = false): Long {
        if (clockLimited) return 0
        val wait = maiaWaitMs.coerceIn(1000, 30000).toLong()
        return if (moveTimeMs == null) wait else minOf(wait, (moveTimeMs.toLong() - elapsedMs.coerceAtLeast(0)).coerceAtLeast(0))
    }

    /** App analysis has no outer UCI go deadline; the internal SF budget is not one. */
    fun maiaWaitForAnalysis(maiaWaitMs: Int): Long = maiaWaitAfterSearch(maiaWaitMs, null, 0)

    /** Preserve Stockfish's objective evaluation, but never expose its raw PV as a Fusion move. */
    fun holdFusionObjective(evaluation: EngineEvaluation): EngineEvaluation =
        evaluation.copy(
            fusionObjectiveLines = evaluation.pvLines, pvLines = emptyList(),
            maiaPredictionUci = null, maiaPredictionSan = null, maiaPredictionSpoken = null,
            maiaConfidence = 0f, maiaPredictsCurrent = false,
            opponentReplyUci = null, opponentReplySan = null,
            premoveUci = null, premoveSan = null, premoveSpoken = null,
            premoveConfidence = 0f, premoveIsSafe = false, premoveReason = "",
            opponentThreatSpoken = ""
        )

    /** Only a full Fusion policy requested at the current Elos can be reused. */
    fun fusionCacheMatches(options: FusionAlphaOptions, cachedElo: Int?, cachedEnemyElo: Int?): Boolean {
        val current = options.clamped()
        return cachedElo == current.uciElo && cachedEnemyElo == current.enemyElo
    }

    /** Hide an old engine's suggestions when a role switch races an in-flight search. */
    fun suppressForeignFusionLines(evaluation: EngineEvaluation, fusionEnabled: Boolean): EngineEvaluation {
        if (!fusionEnabled || evaluation.activeEngineNames.any { it == FusionStockfishClient.ENGINE_NAME } ||
            evaluation.pvLines.any { it.isFusionLine }) return evaluation
        val hasGuidance = evaluation.pvLines.isNotEmpty() || evaluation.maiaPredictionUci != null ||
            evaluation.opponentReplyUci != null || evaluation.premoveUci != null
        if (!hasGuidance) return evaluation
        return holdFusionObjective(evaluation).copy(fusionObjectiveLines = emptyList())
    }

    /** Select the internal Stockfish search profile, independent of the outer request deadline. */
    fun fusionBaseProfile(profiles: List<EngineProfile>): EngineProfile =
        profiles.firstOrNull { it.enabled && it.kind == EngineKind.NATIVE_STOCKFISH_UCI }
            ?: EngineProfile(id = "fusion_wasm", name = FUSION_ALPHA_LABEL,
                kind = EngineKind.NATIVE_STOCKFISH_UCI, depth = 12)

    fun fusionMoveTime(profile: EngineProfile): Int? =
        if (profile.moveTimeMs <= 0) null
        else profile.moveTimeMs.coerceIn(1, 15_000)

    /** Fusion's objective search must not inherit a deliberately weakened bot profile. */
    fun fusionSearchProfile(profile: EngineProfile, options: FusionAlphaOptions, legalMoveCount: Int): EngineProfile {
        if (!profile.enabled || profile.kind != EngineKind.NATIVE_STOCKFISH_UCI) return profile
        val opts = options.clamped()
        val legal = legalMoveCount.coerceIn(1, 256)
        val requested = maxOf(opts.multiPv, if (opts.stockfishWeight == 0) legal else opts.candidateMoves)
        return profile.copy(multiPv = minOf(legal, requested), skillLevel = 20, limitStrength = false)
    }

    /** Converts engine PV lines into side-to-move-perspective Fusion candidates. */
    fun fusionCandidates(
        engineLines: List<PvLine>,
        sideToMove: PieceColor,
        depth: Int = 0
    ): List<FusionCandidate> = engineLines.mapNotNull { line ->
        val move = line.movesUci.firstOrNull()?.lowercase() ?: return@mapNotNull null
        FusionCandidate(
            move = move,
            cp = if (line.scoreAvailable) moverCp(line, sideToMove) else null,
            mate = if (line.scoreAvailable) moverMate(line, sideToMove) else null,
            pv = line.movesUci.map { it.lowercase() },
            depth = depth
        )
    }

    /**
     * Maps a blend result back onto [engineLines]: scored candidates keep their real
     * engine score/PV; an unsearched fallback move becomes a one-move line with
     * [PvLine.scoreAvailable] = false so no centipawn value is fabricated.
     * An empty result returns no Fusion lines. The separate legacy arrow-mode [blend]
     * retains its own Stockfish fallback and is not changed by this rule.
     */
    fun fusionPvLines(
        result: FusionBlendResult,
        engineLines: List<PvLine>,
        fen: String,
        label: String = FUSION_ALPHA_LABEL,
        variant: ChessVariant = ChessVariant.STANDARD
    ): List<PvLine> {
        if (result.ranked.isEmpty()) return emptyList()
        val position = runCatching { ChessBoardEngine.fromFen(fen, variant) }.getOrNull() ?: return emptyList()
        val engineByMove = HashMap<String, PvLine>(engineLines.size * 2)
        for (line in engineLines) {
            val first = line.movesUci.firstOrNull()?.lowercase() ?: continue
            if (!engineByMove.containsKey(first)) engineByMove[first] = line
        }
        val legalMoves = ChessBoardEngine.generateLegalMoves(position).associateBy { it.uci.lowercase() }
        return result.ranked.mapIndexed { index, rankedMove ->
            val base = engineByMove[rankedMove.move]
            if (base != null) {
                base.copy(
                    rank = index + 1,
                    policyProbability = rankedMove.probability,
                    isFusionLine = true,
                    sourceEngine = label
                )
            } else {
                val move = legalMoves[rankedMove.move]
                val san = move?.let { ChessBoardEngine.moveToSan(position, it) } ?: rankedMove.move
                val spoken = ChessBoardEngine.sanToSpoken(san, position.variant)
                PvLine(
                    rank = index + 1,
                    scoreCp = 0,
                    scoreAvailable = false,
                    movesUci = listOf(rankedMove.move),
                    movesSan = listOf(san),
                    bestMoveSpoken = spoken,
                    pvSpoken = listOf(spoken),
                    sourceEngine = label,
                    policyProbability = rankedMove.probability,
                    isFusionLine = true
                )
            }
        }
    }

    /** Port of `scoreValue(candidate)` from blend.js (side-to-move perspective). */
    internal fun candidateScore(candidate: FusionCandidate): Int? {
        val mate = candidate.mate
        if (mate != null) return if (mate > 0) 100_000 - mate else -100_000 - mate
        return candidate.cp
    }

    /** Port of `objectiveRoot(search)` from blend.js. */
    internal fun objectiveRoot(legalUci: Set<String>, candidates: List<FusionCandidate>): FusionCandidate? =
        candidates.filter { it.move in legalUci && candidateScore(it) != null }
            .sortedWith(
                compareByDescending<FusionCandidate> { candidateScore(it)!! }
                    .thenBy { it.move }
            )
            .firstOrNull()
}

/** Fusion α UCI options — exact upstream defaults/ranges from options.js (`definitions`). */
data class FusionAlphaOptions(
    val personality: String = "Balanced",
    /** 0–95 (upstream clamps legacy saved 100 values to 95). Default 60. */
    val stockfishWeight: Int = 60,
    /** 600–3200. Default 2600 (Advanced Elo; >2600 is an uncalibrated assumption). */
    val uciElo: Int = 2600,
    /** 600–3200. Default 1500. */
    val enemyElo: Int = 1500,
    /** 1–256. Default 2. */
    val multiPv: Int = 2,
    /** 1–256. Default 16 — minimum Stockfish alternatives requested in mixed mode. */
    val candidateMoves: Int = 16,
    /** 25–300 (percent; 100 = base temperature). Default 100. */
    val maiaTemperature: Int = 100,
    /** 0–200 (percent). Default 100. */
    val personalityStrength: Int = 100,
    /** 1–100 (percent of the most likely allowed move). Default 50. */
    val humanPlausibility: Int = 50,
    /** 10–1000 cp. Default 100. */
    val scoreWindow: Int = 100,
    /** Enabled by default for mixed selection. */
    val tacticalSafety: Boolean = true,
    /** 0–1000 cp. Default 50; personality multiplies the tolerance. */
    val maxCentipawnLoss: Int = 50,
    /** 0–100 (percent). Default 0 = deterministic ranking. */
    val randomness: Int = 0,
    /** 1–100 (percent). Default 95. */
    val topP: Int = 95,
    /** 0–2147483647. Default 0 = use the app identity seed. */
    val randomSeed: Int = 0,
    /** 0–100. Default 35 — seeded individual style, independent of Personality Strength. */
    val personalVariation: Int = 35,
    /** 1000–30000 ms. Default 10000 — maximum extra wait for the mandatory Maia policy. */
    val maiaWaitMs: Int = 10000,
    val hashMb: Int = 32,
    val moveOverheadMs: Int = 10,
    val showWdl: Boolean = true
) {
    /** Applies the upstream `setOption` spin clamps (round + coerce + combo resolve). */
    fun clamped(): FusionAlphaOptions = copy(
        personality = fusionPersonality(personality).name,
        stockfishWeight = stockfishWeight.coerceIn(0, 95),
        uciElo = uciElo.coerceIn(600, 3200),
        enemyElo = enemyElo.coerceIn(600, 3200),
        multiPv = multiPv.coerceIn(1, 256),
        candidateMoves = candidateMoves.coerceIn(1, 256),
        maiaTemperature = maiaTemperature.coerceIn(25, 300),
        personalityStrength = personalityStrength.coerceIn(0, 200),
        humanPlausibility = humanPlausibility.coerceIn(1, 100),
        scoreWindow = scoreWindow.coerceIn(10, 1000),
        maxCentipawnLoss = maxCentipawnLoss.coerceIn(0, 1000),
        randomness = randomness.coerceIn(0, 100),
        topP = topP.coerceIn(1, 100),
        randomSeed = randomSeed.coerceIn(0, 2147483647),
        personalVariation = personalVariation.coerceIn(0, 100),
        maiaWaitMs = maiaWaitMs.coerceIn(1000, 30000),
        hashMb = hashMb.coerceIn(1, 512),
        moveOverheadMs = moveOverheadMs.coerceIn(0, 5000)
    )

    companion object {
        /** Upstream combo vars for `Personality`, in definition order. */
        val PERSONALITY_NAMES: List<String> = FUSION_PERSONALITIES.map { it.name }
    }
}

/**
 * One upstream personality: `personality(temperature, tolerance, style)` from
 * options.js. Temperature scales the policy log-prob, tolerance scales the
 * Tactical Safety window; style weights feed `personalityAdjustment`.
 */
data class FusionPersonality(
    val name: String,
    val temperature: Double,
    val tolerance: Double,
    val style: Map<String, Double>
)

/** The eleven upstream personalities, verbatim from options.js. */
val FUSION_PERSONALITIES: List<FusionPersonality> = listOf(
    FusionPersonality("Balanced", 1.0, 1.0, emptyMap()),
    FusionPersonality("Human", 1.2, 1.4, emptyMap()),
    FusionPersonality("Solid", 0.9, 0.5, mapOf(
        "kingSafety" to 1.0, "shelter" to 0.8, "rescue" to 0.8, "castle" to 0.4
    )),
    FusionPersonality("Aggressive", 1.1, 1.2, mapOf(
        "check" to 0.5, "capture" to 0.3, "advance" to 0.4, "pawnStorm" to 0.6
    )),
    FusionPersonality("Positional", 1.0, 0.8, mapOf(
        "development" to 0.7, "central" to 0.5, "shelter" to 0.3, "earlyQueen" to -0.5
    )),
    FusionPersonality("Tactical", 0.8, 0.6, mapOf(
        "check" to 0.7, "capture" to 0.4, "rescue" to 0.5
    )),
    FusionPersonality("Bunker Goblin", 0.9, 0.7, mapOf(
        "kingSafety" to 2.0, "shelter" to 2.0, "rescue" to 1.4, "castle" to 1.0,
        "pawnStorm" to -1.0, "earlyQueen" to -1.0
    )),
    FusionPersonality("Porcupine Accountant", 0.85, 0.5, mapOf(
        "rescue" to 2.2, "exchange" to 1.2, "kingSafety" to 1.0, "shelter" to 1.0,
        "check" to -0.3
    )),
    FusionPersonality("Paranoid Turtle", 1.0, 1.1, mapOf(
        "kingSafety" to 2.5, "shelter" to 2.0, "retreat" to 1.4, "rescue" to 2.0,
        "advance" to -0.5, "check" to -0.5
    )),
    FusionPersonality("Caffeinated Squirrel", 1.5, 1.4, mapOf(
        "check" to 1.0, "development" to 1.0, "advance" to 0.8, "pawnStorm" to 1.1,
        "exchange" to -0.4
    )),
    FusionPersonality("Queen Retirement Club", 0.95, 0.8, mapOf(
        "exchange" to 1.7, "queenTrade" to 2.0, "kingSafety" to 1.0, "earlyQueen" to -0.8
    ))
)

/** Case-insensitive upstream combo lookup; unknown names resolve to Balanced. */
fun fusionPersonality(name: String): FusionPersonality =
    FUSION_PERSONALITIES.firstOrNull { it.name.equals(name, ignoreCase = true) }
        ?: FUSION_PERSONALITIES.first()

/** Port of identity.js — deterministic per-seed style and sampling values. */
object FusionIdentity {
    const val MAXIMUM_SEED = 2147483647

    fun isValidSeed(seed: Int): Boolean = seed in 1..MAXIMUM_SEED

    /** Cryptographic nonzero seed, like upstream `createSeed()` (range 1..MAX). */
    fun createSeed(): Int = java.security.SecureRandom().nextInt(MAXIMUM_SEED) + 1

    /**
     * Port of `seededValue(seed, key)` — FNV-1a style mixing with `Math.imul`
     * semantics; returns a double in [0, 1). Separate salts keep fixed style
     * preferences independent of move sampling.
     */
    fun seededValue(seed: Int, key: String): Double {
        var value = seed
        for (char in key) {
            value = (value xor char.code) * 16777619
        }
        value = value xor (value ushr 16)
        value = value * 0x7feb352d
        value = value xor (value ushr 15)
        value = value * 0x846ca68b.toInt()
        value = value xor (value ushr 16)
        return (value.toLong() and 0xFFFFFFFFL) / 4294967296.0
    }

    /**
     * Port of `individualStyle(seed, variation)`: five seeded axes mapped onto the
     * feature weights (defence, initiative, strategy, simplification, caution).
     * Fixed per seed across positions; Personal Variation 0 disables it entirely.
     */
    fun individualStyle(seed: Int, variation: Int): Map<String, Double> {
        fun preference(axis: String): Double =
            (seededValue(seed, "style:$axis") * 2 - 1) * variation / 100.0
        val defense = preference("defense")
        val initiative = preference("initiative")
        val strategy = preference("strategy")
        val simplicity = preference("simplicity")
        val caution = preference("caution")
        return mapOf(
            "kingSafety" to defense * 0.4,
            "shelter" to defense * 0.4,
            "rescue" to defense * 0.3,
            "castle" to defense * 0.2,
            "check" to initiative * 0.3,
            "pawnStorm" to initiative * 0.4,
            "advance" to initiative * 0.2 - caution * 0.2,
            "development" to strategy * 0.4,
            "central" to strategy * 0.3,
            "earlyQueen" to -strategy * 0.2,
            "exchange" to simplicity * 0.4,
            "queenTrade" to simplicity * 0.3,
            "retreat" to caution * 0.3
        )
    }
}

/** One Stockfish root candidate in side-to-move perspective (upstream `candidate`). */
data class FusionCandidate(
    val move: String,
    /** Side-to-move centipawns; null when the move was never scored. */
    val cp: Int? = null,
    /** Side-to-move mate score; null when not a forced mate. */
    val mate: Int? = null,
    val pv: List<String> = listOf(move),
    val depth: Int = 0
)

/** One ranked Fusion α suggestion (upstream blend output entry). */
data class FusionRankedMove(
    val move: String,
    val blendScore: Double,
    /** Raw Maia policy probability for [move]. */
    val probability: Float,
    /** Softmax probability over the ranked set (used by sampling). */
    val blendProbability: Double,
    /** False when Tactical Safety vetoed the move (informational inside fallback). */
    val safe: Boolean,
    /** True when this entry came from the Maia-pool fallback (weight > 0). */
    val maiaFallback: Boolean,
    val cp: Int?,
    val mate: Int?,
    val pv: List<String>,
    val depth: Int
)

/** Result of [FusionBlender.blendAlpha]. */
data class FusionBlendResult(
    val ranked: List<FusionRankedMove>,
    /** True when the #1 suggestion came from the Maia+personality fallback. */
    val usedMaiaFallback: Boolean,
    /** Non-null only when no suggestion could be produced (never raw Stockfish). */
    val unavailableReason: String?
) {
    val isEmpty: Boolean get() = ranked.isEmpty()
}
