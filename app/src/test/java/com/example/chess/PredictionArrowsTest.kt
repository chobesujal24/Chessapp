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

    @Test fun currentBoardPredictionDoesNotMasqueradeAsOpponentReply() {
        val currentEval = eval.copy(opponentReplyUci = null, maiaPredictsCurrent = true)
        assertEquals(PredictionArrows(null, null), predictionArrows(currentEval, showOpponent = true, showHuman = false))
        assertEquals(PredictionArrows(null, "c7c5"), predictionArrows(currentEval, showOpponent = true, showHuman = true))
    }

    @Test fun primaryMaiaSuppressesDuplicateDashedHumanArrowAndFormatsPercent() {
        val pv1 = PvLine(
            rank = 1, scoreCp = 25, movesUci = listOf("e2e4"), movesSan = listOf("e4"),
            bestMoveSpoken = "e4", pvSpoken = listOf("e4"),
            sourceEngine = "Maia 3 (Base)", policyProbability = 0.484f
        )
        val primaryEval = eval.copy(
            pvLines = listOf(pv1),
            opponentReplyUci = null,
            maiaPredictionUci = "e2e4",
            maiaPredictsCurrent = true
        )
        assertEquals(true, primaryEval.isMaiaPrimary)
        assertEquals("48%", pv1.formattedScore)
        assertEquals(PredictionArrows(null, null), predictionArrows(primaryEval, showOpponent = true, showHuman = true))
    }

    @Test fun maiaBadgeAndWinProbabilityFormatting() {
        assertEquals("42%", formatMaiaBadge(0.421f))
        assertEquals("HUM", formatMaiaBadge(0f))
        assertEquals("HUM", formatMaiaBadge(Float.NaN))
        assertEquals("Maia 62%", formatMaiaWinProb(0.62f))
        assertEquals("Maia 62%", formatMaiaWinProb(0.38f))
        assertEquals("62%", formatMaiaWinProb(0.38f, short = true))
        assertEquals(NeuralMaiaRole.PRIMARY, NeuralMaiaRole.fromStored("unknown"))
        assertEquals(NeuralMaiaRole.OVERLAY, NeuralMaiaRole.fromStored("overlay"))
        assertEquals(EvalBarSource.STOCKFISH, EvalBarSource.fromStored(null))
        assertEquals(EvalBarSource.MAIA_WIN_PROB, EvalBarSource.fromStored("maia_win_prob"))
    }
}
