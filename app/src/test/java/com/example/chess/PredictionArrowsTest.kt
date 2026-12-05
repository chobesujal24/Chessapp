package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Test

class PredictionArrowsTest {
    private val eval = EngineEvaluation(
        fen = "position", variant = ChessVariant.STANDARD, depth = 1, nodesEvaluated = 1,
        scoreCpWhite = 0, opponentReplyUci = "e7e5", maiaPredictionUci = "c7c5"
    )

    @Test fun independentTogglesAndDuplicateSuppression() {
        assertEquals(PredictionArrows(null, null), predictionArrows(eval, false, false))
        assertEquals(PredictionArrows("e7e5", null), predictionArrows(eval, true, false))
        assertEquals(PredictionArrows(null, "c7c5"), predictionArrows(eval, false, true))
        assertEquals(PredictionArrows("e7e5", "c7c5"), predictionArrows(eval, true, true))
        assertEquals(PredictionArrows(null, "c7c5"), predictionArrows(eval.copy(opponentReplyUci = "c7c5"), true, true))
        assertEquals(PredictionArrows("c7c5", null), predictionArrows(eval.copy(opponentReplyUci = null), true, false))
    }
}
