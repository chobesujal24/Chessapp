package com.example.chess

import kotlin.math.roundToInt

/** The human-style arrow may describe a reply after the best move, not the current board. */
internal data class PredictionArrows(val opponent: String?, val humanStyle: String?)

internal fun predictionArrows(evaluation: EngineEvaluation, showOpponent: Boolean, showHuman: Boolean): PredictionArrows {
    if (evaluation.isMaiaPrimary) {
        // Solid ranked arrows already show Maia's top policy moves; don't duplicate PV #1
        // with a dashed HUM overlay. Only draw an explicit opponent reply if provided.
        val opponent = evaluation.opponentReplyUci?.takeIf { showOpponent && it.isNotBlank() }
        return PredictionArrows(opponent, null)
    }
    val topSolidUci = evaluation.pvLines.firstOrNull()?.movesUci?.firstOrNull()
    val human = evaluation.maiaPredictionUci?.takeIf {
        showHuman && it.isNotBlank() && !(evaluation.isFusionBlended && it.equals(topSolidUci, ignoreCase = true))
    }
    val fallbackOpp = if (!evaluation.maiaPredictsCurrent) evaluation.maiaPredictionUci else null
    val opponent = (evaluation.opponentReplyUci ?: fallbackOpp)
        ?.takeIf { showOpponent && it.isNotBlank() && it != human }
    return PredictionArrows(opponent, human)
}

/** Crisp pill badge text for a dashed Maia arrow: probability `%` when known, else `HUM`. */
internal fun formatMaiaBadge(confidence: Float): String =
    if (confidence.isFinite() && confidence > 0.005f) {
        "${(confidence.coerceIn(0f, 1f) * 100f).roundToInt()}%"
    } else "HUM"

/** Formats White's expected win probability (`0..1`) from the advantaged side's perspective. */
internal fun formatMaiaWinProb(winProbWhite: Float, short: Boolean = false): String {
    val clamped = winProbWhite.coerceIn(0f, 1f)
    val sidePct = ((if (clamped >= 0.5f) clamped else 1f - clamped) * 100f).roundToInt()
    return if (short) "$sidePct%" else "Maia $sidePct%"
}
