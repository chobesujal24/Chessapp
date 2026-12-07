package com.example.chess

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Immutable
data class ReviewedMove(
    val plyIndex: Int, // 1-based ply
    val mover: PieceColor,
    val move: ChessMove,
    val san: String,
    val uci: String,
    val fenBefore: String,
    val fenAfter: String,
    val evalBeforeCpWhite: Int,
    val evalAfterCpWhite: Int,
    val mateBefore: Int? = null,
    val mateAfter: Int? = null,
    val winPctBeforeWhite: Double,
    val winPctAfterWhite: Double,
    val expectedPointsLost: Double = 0.0,
    val moveAccuracy: Double,
    val quality: MoveQuality,
    val bestMoveUci: String,
    val bestMoveSan: String,
    val bestLineUci: List<String>,
    val bestLineSan: List<String>,
    val coachHeadline: String,
    val coachExplanation: String
)

enum class GameReviewSpeedPreset(
    val label: String,
    val detail: String,
    val moveTimeMs: Int,
    val multiPv: Int = 2
) {
    QUICK("Quick", "0.15s / position · lower depth", moveTimeMs = 150, multiPv = 2),
    FAST("Fast", "0.4s / ply", moveTimeMs = 400, multiPv = 2),
    BALANCED("Balanced", "1.5s / ply", moveTimeMs = 1500, multiPv = 2),
    THOROUGH("Thorough", "5s / ply", moveTimeMs = 5000, multiPv = 2),
    DEEP("Deep", "15s / ply", moveTimeMs = 15000, multiPv = 2);

    companion object {
        fun fromStored(raw: String?): GameReviewSpeedPreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: BALANCED
    }
}

enum class GameReviewSubMode {
    NORMAL,
    SHOWING_BEST,
    SHOWING_LINE,
    RETRY_ATTEMPT,
    EXPLORING_VARIATION
}

@Immutable
data class RetryFeedback(
    val succeeded: Boolean,
    val attemptedSan: String,
    val message: String
)

@Immutable
data class GameReviewUiState(
    val sessionId: Long = 0L,
    val isActive: Boolean = false,
    val isAnalyzing: Boolean = false,
    val analysisCancelled: Boolean = false,
    val analysisError: String? = null,
    val speedPreset: GameReviewSpeedPreset = GameReviewSpeedPreset.BALANCED,
    val estimatedRemainingSec: Int? = null,
    val analyzedPlies: Int = 0,
    val totalPlies: Int = 0,
    val whiteName: String = "White",
    val blackName: String = "Black",
    val whiteElo: Int? = null,
    val blackElo: Int? = null,
    val result: String = "*",
    val timeControl: String = "",
    val openingName: String = "",
    val eco: String = "",
    val site: String = "",
    val sourceUrl: String = "",
    val variant: ChessVariant = ChessVariant.STANDARD,
    val positions: List<ChessPosition> = emptyList(),
    val reviewedMoves: List<ReviewedMove> = emptyList(),
    val currentPlyIndex: Int = 0, // 0 = starting position, 1..N = after ply N
    val whiteAccuracy: Double = 0.0,
    val blackAccuracy: Double = 0.0,
    // This uncalibrated heuristic is not Chess.com's game rating or an official Elo.
    val whiteEstimatedElo: Int = 1200,
    val blackEstimatedElo: Int = 1200,
    val sourceWhiteAccuracy: Double? = null,
    val sourceBlackAccuracy: Double? = null,
    val analysisSources: Set<String> = emptySet(),
    val minAnalysisDepth: Int? = null,
    val maxAnalysisDepth: Int? = null,
    val whiteCounts: Map<MoveQuality, Int> = emptyMap(),
    val blackCounts: Map<MoveQuality, Int> = emptyMap(),
    val keyMomentPlies: List<Int> = emptyList(),
    val subMode: GameReviewSubMode = GameReviewSubMode.NORMAL,
    val showLineStep: Int = 0,
    val retryFeedback: RetryFeedback? = null,
    val selectedTabIndex: Int = 1, // 1 = Summary Overview (landing), 0 = Move-by-Move Review
    val boardFlipped: Boolean = false,
    val variationPositions: List<ChessPosition> = emptyList(),
    val variationMovesSan: List<String> = emptyList(),
    val variationLastMove: ChessMove? = null,
    val variationEvaluation: EngineEvaluation? = null,
    val isEvaluatingVariation: Boolean = false
) {
    val currentReviewedMove: ReviewedMove?
        get() = if (currentPlyIndex in 1..reviewedMoves.size) reviewedMoves[currentPlyIndex - 1] else null

    val currentPosition: ChessPosition
        get() = positions.getOrElse(currentPlyIndex.coerceIn(0, (positions.size - 1).coerceAtLeast(0))) {
            ChessBoardEngine.initialPosition(variant)
        }

    val isExploringVariation: Boolean
        get() = subMode == GameReviewSubMode.EXPLORING_VARIATION && variationPositions.isNotEmpty()

    val progressFraction: Float
        get() = if (totalPlies <= 0) 0f else (analyzedPlies.toFloat() / totalPlies.toFloat()).coerceIn(0f, 1f)
}

/**
 * Local, approximate review. Accuracy uses a Lichess-inspired win-chance curve and
 * weighted/harmonic aggregation; it is NOT Chess.com's private CAPS2 algorithm.
 * Classifications and the single-game rating are heuristic, not calibrated equivalents.
 */
object GameReviewAnalyzer {

    internal fun reviewEngineProfileFor(preset: GameReviewSpeedPreset): List<EngineProfile> = listOf(
        EngineProfile(
            id = StockfishProfiles.FULL_ID,
            name = "Game Review Engine",
            kind = EngineKind.NATIVE_STOCKFISH_UCI,
            enabled = true,
            multiPv = preset.multiPv,
            depth = 0,
            skillLevel = 20,
            threads = 1,
            limitStrength = false,
            moveTimeMs = preset.moveTimeMs
        )
    )

    internal val reviewEngineProfile: List<EngineProfile> =
        reviewEngineProfileFor(GameReviewSpeedPreset.DEEP)

    /**
     * Converts White centipawn evaluation (or forced mate) to Expected Points in [0.00, 1.00],
     * matching the logistic win-expectancy curve used by modern chess review engines.
     */
    fun expectedPointsWhite(cpWhite: Int, mateIn: Int? = null): Double {
        if (mateIn != null) {
            // Terminal positions are reported as mate 0 for both colors; the white-oriented
            // score is the only way to distinguish a white win from a black win here.
            return when { mateIn > 0 -> 1.0; mateIn < 0 -> 0.0; cpWhite > 0 -> 1.0; cpWhite < 0 -> 0.0; else -> 0.5 }
        }
        val clamped = cpWhite.coerceIn(-1400, 1400).toDouble()
        val raw = 0.5 + 0.5 * (2.0 / (1.0 + exp(-0.00368208 * clamped)) - 1.0)
        return raw.coerceIn(0.0, 1.0)
    }

    /**
     * Expected White win percentage [0..100] derived directly from Expected Points.
     */
    fun winProbabilityWhite(cpWhite: Int, mateIn: Int? = null): Double =
        expectedPointsWhite(cpWhite, mateIn) * 100.0

    /**
     * Converts mover expected-points loss to a Lichess-inspired move accuracy [0..100].
     */
    fun moveAccuracyFromEpl(expectedPointsLost: Double): Double {
        val epl = expectedPointsLost.coerceIn(0.0, 1.0)
        if (epl <= 0.0) return 100.0
        val acc = 103.1668100711649 * exp(-4.354415386753951 * epl) - 3.166924740191411 + 1.0
        return acc.coerceIn(0.0, 100.0)
    }

    /**
     * Convenience wrapper taking win percentages [0..100].
     */
    fun moveAccuracyPercent(winPctBeforeMover: Double, winPctAfterMover: Double): Double {
        val epl = ((winPctBeforeMover - winPctAfterMover) / 100.0).coerceAtLeast(0.0)
        return moveAccuracyFromEpl(epl)
    }

    /**
     * Game-wide volatility windows include both players' positions. A side's moves
     * share those weights; the arithmetic and ordinary harmonic means are averaged.
     * Like Lichess, book moves count at their measured accuracy, not an automatic 100.
     * We preserve our top-move horizon guard and mate convention, so this is inspired
     * by, not an exact reproduction of, Lichess's full analysis pipeline.
     */
    fun computeAggregateAccuracy(moves: List<ReviewedMove>, mover: PieceColor? = null): Double {
        if (moves.isEmpty()) return 0.0
        val wins = listOf(moves.first().winPctBeforeWhite) + moves.map { it.winPctAfterWhite }
        val window = (moves.size / 10).coerceIn(2, 8).coerceAtMost(wins.size)
        var weightedSum = 0.0
        var totalWeight = 0.0
        var inverseSum = 0.0
        var count = 0
        moves.forEachIndexed { index, move ->
            if (mover != null && move.mover != mover) return@forEachIndexed
            val start = (index - (window - 2)).coerceAtLeast(0).coerceAtMost(wins.size - window)
            val slice = wins.subList(start, start + window)
            val mean = slice.average()
            val variance = slice.sumOf { (it - mean) * (it - mean) } / slice.size
            val weight = sqrt(variance).coerceIn(0.5, 12.0)
            val accuracy = move.moveAccuracy.coerceIn(0.0, 100.0)
            weightedSum += accuracy * weight
            totalWeight += weight
            inverseSum += 1.0 / accuracy.coerceAtLeast(1.0)
            count++
        }
        if (count == 0) return 0.0
        return ((weightedSum / totalWeight + count / inverseSum) / 2.0).coerceIn(0.0, 100.0)
    }

    /** Average centipawn loss, capped per move to prevent mate scores dominating. */
    fun averageCentipawnLoss(moves: List<ReviewedMove>, mover: PieceColor): Double? {
        val playerMoves = moves.filter { it.mover == mover }
        if (playerMoves.isEmpty()) return null
        return playerMoves.map { move ->
            val delta = if (mover == PieceColor.WHITE) move.evalBeforeCpWhite - move.evalAfterCpWhite
                else move.evalAfterCpWhite - move.evalBeforeCpWhite
            if (move.expectedPointsLost <= 0.0) 0.0 else delta.coerceIn(0, 1000).toDouble()
        }.average()
    }

    /**
     * Rough, uncalibrated heuristic (not an official rating, nor Chess.com's game rating).
     * Kept for compatibility; the UI does not present this as a measured game rating.
     */
    fun estimateGameElo(accuracy: Double, opponentElo: Int? = null): Int {
        val clampedAcc = accuracy.coerceIn(20.0, 100.0)
        val baseFromAcc = when {
            clampedAcc >= 95.0 -> 2400 + ((clampedAcc - 95.0) * 90.0)
            clampedAcc >= 85.0 -> 1850 + ((clampedAcc - 85.0) * 55.0)
            clampedAcc >= 75.0 -> 1300 + ((clampedAcc - 75.0) * 55.0)
            clampedAcc >= 60.0 -> 700 + ((clampedAcc - 60.0) * 40.0)
            else -> 350 + ((clampedAcc - 20.0) * 8.75)
        }
        val blended = if (opponentElo != null && opponentElo in 300..3200) {
            baseFromAcc * 0.70 + opponentElo * 0.30
        } else {
            baseFromAcc
        }
        return (((blended / 50.0).roundToInt()) * 50).coerceIn(400, 2900)
    }

    /**
     * Classifies a single ply strictly using Expected Points Lost (EPL in [0.0, 1.0]):
     *  - Book: Opening theory move with EPL <= 0.04
     *  - Brilliant (!!): Sound material sacrifice with EPL <= 0.02 in a non-trivial position
     *  - Great (!): Top engine move with >= 0.12 EP gap over 2nd-best move (or clutch save)
     *  - Best (★): Top engine move or EPL <= 0.005
     *  - Excellent (👍): 0.005 < EPL <= 0.02
     *  - Good (✓): 0.02 < EPL <= 0.05
     *  - Inaccuracy (?!): 0.05 < EPL <= 0.10
     *  - Miss (✕): Missed forced mate OR failed to punish opponent's error (EPL > 0.10 while still not lost)
     *  - Mistake (?): 0.10 < EPL <= 0.20
     *  - Blunder (??): EPL > 0.20 (or allowed forced mate)
     *
     * Includes a centipawn backstop so already-crushing (+7.0+) or already-hopeless positions
     * are not unfairly escalated into Blunders on minor practical slips.
     */
    fun classifyPly(
        isBookMove: Boolean,
        isTopEngineMove: Boolean,
        isSacrifice: Boolean,
        winPctBeforeMover: Double,
        winPctAfterMover: Double,
        secondBestGapWinPct: Double,
        prevMoveWasOpponentBlunderOrMistake: Boolean,
        missedForcedMate: Boolean,
        allowedForcedMate: Boolean
    ): MoveQuality {
        val epBefore = (winPctBeforeMover / 100.0).coerceIn(0.0, 1.0)
        val epAfter = (winPctAfterMover / 100.0).coerceIn(0.0, 1.0)
        val rawEpl = if (isTopEngineMove) 0.0 else (epBefore - epAfter).coerceAtLeast(0.0)
        val secondBestGapEp = (secondBestGapWinPct / 100.0).coerceAtLeast(0.0)

        // Centipawn/endgame backstop: if still completely winning (>96% EP) or already dead-lost (<6% EP),
        // avoid escalating small practical inaccuracies into Blunders unless walking into mate.
        val epl = when {
            allowedForcedMate -> rawEpl
            epAfter >= 0.96 && !missedForcedMate -> rawEpl.coerceAtMost(0.04)
            epBefore <= 0.06 -> rawEpl.coerceAtMost(0.08)
            else -> rawEpl
        }

        if (isBookMove && epl <= 0.04) return MoveQuality.BOOK
        if (allowedForcedMate && rawEpl > 0.08) return MoveQuality.BLUNDER
        if (isSacrifice && epl <= 0.02 && epAfter >= 0.44 && epBefore <= 0.93) {
            return MoveQuality.BRILLIANT
        }
        val isClutchSave = epBefore <= 0.45 && epAfter >= 0.50 && secondBestGapEp >= 0.08
        if ((isTopEngineMove || epl <= 0.005) && (secondBestGapEp >= 0.12 || isClutchSave) && epAfter >= 0.35) {
            return MoveQuality.GREAT
        }
        if (isTopEngineMove || epl <= 0.005) return MoveQuality.BEST
        if (epl <= 0.02) return MoveQuality.EXCELLENT
        if (epl <= 0.05) return MoveQuality.GOOD
        if (missedForcedMate && rawEpl > 0.10) return MoveQuality.MISS
        if (epl <= 0.10) return MoveQuality.INACCURACY
        if (prevMoveWasOpponentBlunderOrMistake && epBefore >= 0.62 && epAfter >= 0.35 && epl > 0.10) {
            return MoveQuality.MISS
        }
        if (epl <= 0.20) return MoveQuality.MISTAKE
        return MoveQuality.BLUNDER
    }

    suspend fun analyzeGame(
        game: ParsedPgnGame,
        coordinator: MultiEngineCoordinator,
        sessionId: Long = System.nanoTime(),
        preset: GameReviewSpeedPreset = GameReviewSpeedPreset.BALANCED,
        onProgress: (GameReviewUiState) -> Unit
    ): GameReviewUiState = analyzeGameWithEvaluator(
        game = game,
        sessionId = sessionId,
        onProgress = onProgress,
        evaluate = { pos, history ->
            evaluateReviewPosition(pos, coordinator, history, preset = preset)
        },
        preset = preset
    )

    internal suspend fun evaluateReviewPosition(
        pos: ChessPosition,
        coordinator: MultiEngineCoordinator,
        history: List<ChessPosition> = emptyList(),
        preset: GameReviewSpeedPreset = GameReviewSpeedPreset.BALANCED
    ): EngineEvaluation {
        require(pos.variant in setOf(ChessVariant.STANDARD, ChessVariant.CHESS960)) { "Stockfish review supports standard chess and Chess960 only." }
        val result = coordinator.evaluateForGameReview(
            pos = pos, profile = reviewEngineProfileFor(preset).single(), history = history
        )
        require(result.activeEngineNames.any { it == StockfishProfiles.FULL_NAME || it == "Local rules" }) { "Stockfish 19 Full is unavailable; review was stopped." }
        return result
    }

    internal suspend fun analyzeGameWithEvaluator(
        game: ParsedPgnGame,
        sessionId: Long,
        onProgress: (GameReviewUiState) -> Unit,
        evaluate: suspend (ChessPosition, List<ChessPosition>) -> EngineEvaluation
    ): GameReviewUiState = analyzeGameWithEvaluator(
        game = game,
        sessionId = sessionId,
        preset = GameReviewSpeedPreset.BALANCED,
        onProgress = onProgress,
        evaluate = evaluate
    )

    internal suspend fun analyzeGameWithEvaluator(
        game: ParsedPgnGame,
        sessionId: Long,
        preset: GameReviewSpeedPreset,
        onProgress: (GameReviewUiState) -> Unit,
        evaluate: suspend (ChessPosition, List<ChessPosition>) -> EngineEvaluation
    ): GameReviewUiState = withContext(Dispatchers.Default) {
        require(game.positions.size == game.plies.size + 1) { "Incomplete game positions." }
        val total = game.plies.size
        val reviewed = mutableListOf<ReviewedMove>()
        val uciPrefix = mutableListOf<String>()
        val initialEtaSec = ((total.toLong() + 1L) * preset.moveTimeMs.toLong() / 1000L).toInt().takeIf { total > 0 }

        var baseState = GameReviewUiState(
            sessionId = sessionId,
            isActive = true,
            isAnalyzing = true,
            speedPreset = preset,
            estimatedRemainingSec = initialEtaSec,
            analyzedPlies = 0,
            totalPlies = total,
            whiteName = game.whiteName,
            blackName = game.blackName,
            whiteElo = game.whiteElo,
            blackElo = game.blackElo,
            result = game.result,
            timeControl = game.timeControl,
            openingName = game.openingName,
            eco = game.eco,
            site = game.site,
            sourceUrl = game.sourceUrl,
            sourceWhiteAccuracy = game.sourceWhiteAccuracy,
            sourceBlackAccuracy = game.sourceBlackAccuracy,
            variant = game.variant,
            positions = game.positions,
            currentPlyIndex = 0,
            selectedTabIndex = 1 // Open on Summary Overview first
        )
        onProgress(baseState)

        if (total == 0) {
            val done = baseState.copy(isAnalyzing = false)
            onProgress(done)
            return@withContext done
        }

        // Pre-evaluate starting position once.
        val analysisStartNanos = System.nanoTime()
        var prevEval = evaluate(game.positions[0], emptyList())
        val sources = mutableSetOf<String>()
        val depths = mutableListOf<Int>()
        fun recordSearch(eval: EngineEvaluation) {
            val active = eval.activeEngineNames.filterNot { it == "Local rules" }
            if (active.isNotEmpty()) { sources.addAll(active); depths.add(eval.depth) }
        }
        recordSearch(prevEval)
        var prevQuality: MoveQuality? = null

        for (idx in 0 until total) {
            currentCoroutineContext().ensureActive()
            val ply = game.plies[idx]
            val posBefore = game.positions[idx]
            val posAfter = game.positions[idx + 1]

            // Preserve real position history for repetition-aware engine evaluation.
            val afterEval = evaluate(posAfter, game.positions.take(idx + 1))
            recordSearch(afterEval)

            val pv1 = prevEval.pvLines.getOrNull(0)
            val pv2 = prevEval.pvLines.getOrNull(1)
            val bestUci = pv1?.movesUci?.firstOrNull()
                ?: error("Review engine did not return a legal move at ply ${idx + 1}.")
            val bestSan = pv1?.movesSan?.firstOrNull() ?: bestUci
            val isTopEngineMove = bestUci.equals(ply.uci, ignoreCase = true)

            // Horizon-parity guard: anchor best-move eval to pv1 score, and when mover played
            // the exact top engine move, keep EPL = 0 so 1-ply depth shift never creates phantom drops.
            val evalBeforeCp = pv1?.scoreCp ?: prevEval.scoreCpWhite
            val mateBefore = pv1?.mateIn ?: prevEval.mateIn
            val evalAfterCp = afterEval.scoreCpWhite
            val mateAfter = afterEval.mateIn

            val winBeforeWhite = winProbabilityWhite(evalBeforeCp, mateBefore)
            val winAfterWhite = winProbabilityWhite(evalAfterCp, mateAfter)

            fun mateWinner(mate: Int?, cp: Int): PieceColor? = when {
                mate == null -> null
                mate > 0 || (mate == 0 && cp > 0) -> PieceColor.WHITE
                mate < 0 || (mate == 0 && cp < 0) -> PieceColor.BLACK
                else -> null
            }
            val winnerBefore = mateWinner(mateBefore, evalBeforeCp)
            val winnerAfter = mateWinner(mateAfter, evalAfterCp)
            val missedForcedMate = winnerBefore == ply.mover && winnerAfter != ply.mover
            val allowedForcedMate = winnerAfter == ply.mover.opposite() && winnerBefore != ply.mover.opposite()
            // A later search may discover a forced mate the previous search missed.
            // Do not blindly give a top move zero loss when that happens.
            val topMoveWithoutMateSwing = isTopEngineMove && !missedForcedMate && !allowedForcedMate
            val isWhiteMove = ply.mover == PieceColor.WHITE
            val rawWinBeforeMover = if (isWhiteMove) winBeforeWhite else 100.0 - winBeforeWhite
            val rawWinAfterMover = if (isWhiteMove) winAfterWhite else 100.0 - winAfterWhite
            val effectiveWinAfterMover = if (topMoveWithoutMateSwing) {
                maxOf(rawWinBeforeMover, rawWinAfterMover)
            } else {
                rawWinAfterMover
            }

            val secondBestGapWin = if (pv1 != null && pv2 != null) {
                val w1 = winProbabilityWhite(pv1.scoreCp, pv1.mateIn)
                val w2 = winProbabilityWhite(pv2.scoreCp, pv2.mateIn)
                val m1 = if (isWhiteMove) w1 else 100.0 - w1
                val m2 = if (isWhiteMove) w2 else 100.0 - w2
                (m1 - m2).coerceAtLeast(0.0)
            } else {
                0.0
            }

            uciPrefix.add(ply.uci)
            val recognizedOpening = if (idx < 14 && game.variant == ChessVariant.STANDARD) {
                OpeningExplorer.recognize(uciPrefix, posAfter)
            } else null
            val isBookMove = idx < 12 && game.variant == ChessVariant.STANDARD &&
                game.startPosition.toFen() == ChessBoardEngine.initialPosition(ChessVariant.STANDARD).toFen() &&
                OpeningExplorer.isKnownBookPrefix(uciPrefix)

            val isSacrifice = isMaterialSacrifice(posBefore, posAfter, ply.move, ply.mover)
            val prevWasOppError = prevQuality == MoveQuality.MISTAKE ||
                prevQuality == MoveQuality.BLUNDER ||
                prevQuality == MoveQuality.MISS

            val quality = classifyPly(
                isBookMove = isBookMove,
                isTopEngineMove = topMoveWithoutMateSwing,
                isSacrifice = isSacrifice,
                winPctBeforeMover = rawWinBeforeMover,
                winPctAfterMover = effectiveWinAfterMover,
                secondBestGapWinPct = secondBestGapWin,
                prevMoveWasOpponentBlunderOrMistake = prevWasOppError,
                missedForcedMate = missedForcedMate,
                allowedForcedMate = allowedForcedMate
            )

            val epl = if (topMoveWithoutMateSwing) 0.0 else ((rawWinBeforeMover - effectiveWinAfterMover) / 100.0).coerceIn(0.0, 1.0)
            val moveAcc = moveAccuracyFromEpl(epl)

            val (headline, explanation) = buildCoachCommentary(
                ply = ply,
                quality = quality,
                bestSan = bestSan,
                evalBeforeCp = evalBeforeCp,
                evalAfterCp = evalAfterCp,
                mateAfter = mateAfter,
                openingName = recognizedOpening?.name
            )

            reviewed.add(
                ReviewedMove(
                    plyIndex = ply.plyIndex,
                    mover = ply.mover,
                    move = ply.move,
                    san = ply.san,
                    uci = ply.uci,
                    fenBefore = ply.fenBefore,
                    fenAfter = ply.fenAfter,
                    evalBeforeCpWhite = evalBeforeCp,
                    evalAfterCpWhite = evalAfterCp,
                    mateBefore = mateBefore,
                    mateAfter = mateAfter,
                    winPctBeforeWhite = winBeforeWhite,
                    winPctAfterWhite = winAfterWhite,
                    expectedPointsLost = epl,
                    moveAccuracy = moveAcc,
                    quality = quality,
                    bestMoveUci = bestUci,
                    bestMoveSan = bestSan,
                    bestLineUci = pv1?.movesUci.orEmpty(),
                    bestLineSan = pv1?.movesSan.orEmpty(),
                    coachHeadline = headline,
                    coachExplanation = explanation
                )
            )

            prevEval = afterEval
            prevQuality = quality

            if ((idx + 1) % 2 == 0 || idx == 0 || idx == total - 1) {
                val donePlies = idx + 1
                val remainingPlies = (total - donePlies).coerceAtLeast(0)
                val elapsedMs = (System.nanoTime() - analysisStartNanos) / 1_000_000L
                val etaSec = if (remainingPlies == 0) 0 else {
                    val avgPerEvalMs = (elapsedMs / (donePlies + 1L)).coerceAtLeast(50L)
                    ((avgPerEvalMs * remainingPlies + 999L) / 1000L).toInt()
                }
                baseState = buildSummarySnapshot(
                    base = baseState.copy(
                        analysisSources = sources.toSet(),
                        minAnalysisDepth = depths.minOrNull(),
                        maxAnalysisDepth = depths.maxOrNull(),
                        estimatedRemainingSec = etaSec
                    ),
                    reviewed = reviewed.toList(),
                    isAnalyzing = idx < total - 1
                )
                onProgress(baseState)
            }
        }

        val finalState = buildSummarySnapshot(
            base = baseState.copy(
                analysisSources = sources.toSet(),
                minAnalysisDepth = depths.minOrNull(),
                maxAnalysisDepth = depths.maxOrNull(),
                estimatedRemainingSec = null
            ),
            reviewed = reviewed.toList(),
            isAnalyzing = false
        ).copy(
            currentPlyIndex = if (reviewed.isNotEmpty()) 1 else 0
        )
        onProgress(finalState)
        finalState
    }

    fun formatEta(seconds: Int?): String {
        val s = seconds ?: return ""
        if (s <= 0) return "Finishing…"
        val m = s / 60
        val rem = s % 60
        return if (m > 0) "~${m}m ${rem}s left" else "~${rem}s left"
    }

    suspend fun evaluateRetryAttempt(
        reviewedMove: ReviewedMove,
        attemptedMove: ChessMove,
        variant: ChessVariant,
        coordinator: MultiEngineCoordinator,
        preset: GameReviewSpeedPreset = GameReviewSpeedPreset.BALANCED
    ): RetryFeedback = withContext(Dispatchers.Default) {
        val posBefore = ChessBoardEngine.fromFen(reviewedMove.fenBefore, variant)
        val san = ChessBoardEngine.moveToSan(posBefore, attemptedMove)

        if (attemptedMove.uci.equals(reviewedMove.bestMoveUci, ignoreCase = true)) {
            return@withContext RetryFeedback(
                succeeded = true,
                attemptedSan = san,
                message = "$san is the best move! You found the strongest continuation."
            )
        }
        if (attemptedMove.uci.equals(reviewedMove.uci, ignoreCase = true)) {
            return@withContext RetryFeedback(
                succeeded = false,
                attemptedSan = san,
                message = "$san was the move played in the game. Try finding a stronger option."
            )
        }

        val posAfter = ChessBoardEngine.applyMoveUnchecked(posBefore, attemptedMove)
        val evalAfter = evaluateReviewPosition(posAfter, coordinator, preset = preset)
        val winAfterWhite = winProbabilityWhite(evalAfter.scoreCpWhite, evalAfter.mateIn)
        val isWhite = reviewedMove.mover == PieceColor.WHITE
        val winBeforeMover = if (isWhite) reviewedMove.winPctBeforeWhite else 100.0 - reviewedMove.winPctBeforeWhite
        val winAfterMover = if (isWhite) winAfterWhite else 100.0 - winAfterWhite
        val epl = ((winBeforeMover - winAfterMover) / 100.0).coerceAtLeast(0.0)

        return@withContext when {
            epl <= 0.035 -> RetryFeedback(
                succeeded = true,
                attemptedSan = san,
                message = "Nice find! $san keeps your advantage (${formatCp(evalAfter.scoreCpWhite, evalAfter.mateIn)})."
            )
            epl <= 0.08 -> RetryFeedback(
                succeeded = true,
                attemptedSan = san,
                message = "Solid improvement! $san is much cleaner than ${reviewedMove.san}, though ${reviewedMove.bestMoveSan} is sharpest."
            )
            else -> RetryFeedback(
                succeeded = false,
                attemptedSan = san,
                message = "$san still drops too much advantage (${formatCp(evalAfter.scoreCpWhite, evalAfter.mateIn)}). Try again or tap Best."
            )
        }
    }

    private fun buildSummarySnapshot(
        base: GameReviewUiState,
        reviewed: List<ReviewedMove>,
        isAnalyzing: Boolean
    ): GameReviewUiState {
        val whiteMoves = reviewed.filter { it.mover == PieceColor.WHITE }
        val blackMoves = reviewed.filter { it.mover == PieceColor.BLACK }

        val whiteAcc = computeAggregateAccuracy(reviewed, PieceColor.WHITE)
        val blackAcc = computeAggregateAccuracy(reviewed, PieceColor.BLACK)

        val wCounts = MoveQuality.entries.associateWith { q -> whiteMoves.count { it.quality == q } }
        val bCounts = MoveQuality.entries.associateWith { q -> blackMoves.count { it.quality == q } }
        val keyMoments = reviewed.filter { it.quality.isKeyMoment }.map { it.plyIndex }

        return base.copy(
            isAnalyzing = isAnalyzing,
            analyzedPlies = reviewed.size,
            reviewedMoves = reviewed,
            whiteAccuracy = whiteAcc,
            blackAccuracy = blackAcc,
            whiteEstimatedElo = estimateGameElo(whiteAcc, base.blackElo),
            blackEstimatedElo = estimateGameElo(blackAcc, base.whiteElo),
            whiteCounts = wCounts,
            blackCounts = bCounts,
            keyMomentPlies = keyMoments
        )
    }

    private fun isMaterialSacrifice(
        posBefore: ChessPosition,
        posAfter: ChessPosition,
        move: ChessMove,
        mover: PieceColor
    ): Boolean {
        val movingPiece = posBefore.pieceAt(move.from) ?: return false
        if (movingPiece.type == PieceType.PAWN || movingPiece.type == PieceType.KING) return false
        val captured = posBefore.pieceAt(move.to)
        val attackedByEnemy = ChessBoardEngine.isSquareAttacked(posAfter, move.to, mover.opposite())
        if (!attackedByEnemy) return false

        // Must genuinely offer net material (piece moved is worth >= 200cp more than what it captured,
        // and square is either undefended or attacked by a lower-value enemy piece).
        val netValueRisk = movingPiece.type.valueCp - (captured?.type?.valueCp ?: 0)
        if (netValueRisk < 200) return false

        val defendedByOwn = ChessBoardEngine.isSquareAttacked(posAfter, move.to, mover)
        if (!defendedByOwn) return true

        // If defended, check whether an enemy piece of strictly lower value attacks the destination square
        val oppMoves = ChessBoardEngine.generateLegalMoves(posAfter)
        val cheapestAttackerValue = oppMoves
            .filter { it.to == move.to }
            .mapNotNull { posAfter.pieceAt(it.from)?.type?.valueCp }
            .minOrNull() ?: return false
        return movingPiece.type.valueCp - cheapestAttackerValue >= 170
    }

    private fun buildCoachCommentary(
        ply: ParsedPly,
        quality: MoveQuality,
        bestSan: String,
        evalBeforeCp: Int,
        evalAfterCp: Int,
        mateAfter: Int?,
        openingName: String?
    ): Pair<String, String> {
        val scoreStr = formatCp(evalAfterCp, mateAfter)
        val headline = when (quality) {
            MoveQuality.BRILLIANT -> "${ply.san} is Brilliant!"
            MoveQuality.GREAT -> "${ply.san} is a Great move!"
            MoveQuality.BEST -> "${ply.san} is the Best move"
            MoveQuality.EXCELLENT -> "${ply.san} is Excellent"
            MoveQuality.GOOD -> "${ply.san} is a Good move"
            MoveQuality.BOOK -> "${ply.san} is a Book move"
            MoveQuality.INACCURACY -> "${ply.san} is an Inaccuracy"
            MoveQuality.MISTAKE -> "${ply.san} is a Mistake"
            MoveQuality.MISS -> "${ply.san} is a Miss"
            MoveQuality.BLUNDER -> "${ply.san} is a Blunder"
        }

        val body = when (quality) {
            MoveQuality.BRILLIANT -> "A possible material sacrifice that the engine evaluates at $scoreStr. Verify the continuation at greater depth."
            MoveQuality.GREAT -> "A strong move with a large gap to the engine’s next line ($scoreStr)."
            MoveQuality.BEST -> if (bestSan == ply.san) "The engine’s top choice at this search depth ($scoreStr)." else "Close to the engine’s top choice, $bestSan ($scoreStr)."
            MoveQuality.EXCELLENT -> "Very accurate move ($scoreStr). ${if (bestSan != ply.san) "$bestSan was slightly sharper." else ""}".trim()
            MoveQuality.GOOD -> "Solid continuation ($scoreStr), though $bestSan kept a bit more pressure."
            MoveQuality.BOOK -> if (!openingName.isNullOrBlank()) "Standard opening theory in the $openingName." else "Mainline opening theory."
            MoveQuality.INACCURACY -> "Allows the opponent some counterplay ($scoreStr). $bestSan was more precise."
            MoveQuality.MISTAKE -> "Gives away significant advantage (${formatCp(evalBeforeCp, null)} → $scoreStr). $bestSan was stronger."
            MoveQuality.MISS -> "The engine preferred $bestSan; review the line for the missed opportunity ($scoreStr)."
            MoveQuality.BLUNDER -> "The evaluation dropped (${formatCp(evalBeforeCp, null)} → $scoreStr). The engine preferred $bestSan."
        }
        return headline to body
    }

    /** White-oriented mate score, including terminal mate zero. */
    fun mateIsWhiteWin(cpWhite: Int, mateIn: Int): Boolean =
        mateIn > 0 || (mateIn == 0 && cpWhite > 0)

    fun formatCp(cpWhite: Int, mateIn: Int?): String = when {
        mateIn != null -> if (mateIsWhiteWin(cpWhite, mateIn)) "M$mateIn" else "-M${abs(mateIn)}"
        cpWhite >= 0 -> "+${String.format(Locale.US, "%.2f", cpWhite / 100.0)}"
        else -> String.format(Locale.US, "%.2f", cpWhite / 100.0)
    }
}
