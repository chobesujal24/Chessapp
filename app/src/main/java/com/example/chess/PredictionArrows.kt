package com.example.chess

/** The human-style arrow may describe a reply after the best move, not the current board. */
internal data class PredictionArrows(val opponent: String?, val humanStyle: String?)

internal fun predictionArrows(evaluation: EngineEvaluation, showOpponent: Boolean, showHuman: Boolean): PredictionArrows {
    val human = evaluation.maiaPredictionUci?.takeIf { showHuman && it.isNotBlank() }
    val opponent = (evaluation.opponentReplyUci ?: evaluation.maiaPredictionUci)
        ?.takeIf { showOpponent && it.isNotBlank() && it != human }
    return PredictionArrows(opponent, human)
}
