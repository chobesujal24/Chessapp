package com.example.chess

import org.junit.Assert.*
import org.junit.Test

class FusionAlphaBlendTest {
    private val fen = "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1"
    private val legal = setOf("e2e3", "e2e4")
    private fun blend(
        policy: Map<String, Float>,
        candidates: List<FusionCandidate>,
        options: FusionAlphaOptions = FusionAlphaOptions(personalVariation = 0)
    ) = FusionBlender.blendAlpha(options, legal, policy, candidates, emptyMap(), 1, fen)

    @Test fun defaultsAndClamps() {
        val options = FusionAlphaOptions().clamped()
        assertEquals(60, options.stockfishWeight)
        assertEquals(16, options.candidateMoves)
        assertEquals(95, options.copy(stockfishWeight = 100).clamped().stockfishWeight)
        assertEquals(0, options.copy(maxCentipawnLoss = -1).clamped().maxCentipawnLoss)
        assertEquals(11, FUSION_PERSONALITIES.size)
    }

    @Test fun identityMatchesUpstreamJavascriptVectors() {
        assertEquals(0.3950773417018354, FusionIdentity.seededValue(1, "style:defense"), 0.0)
        assertEquals(0.07953424123115838, FusionIdentity.seededValue(Int.MAX_VALUE, "sample:gate:abc"), 0.0)
    }

    @Test fun noPolicyNeverReturnsStockfish() {
        val result = blend(emptyMap(), listOf(FusionCandidate("e2e4", cp = 100)))
        assertTrue(result.ranked.isEmpty())
        assertNotNull(result.unavailableReason)
    }

    @Test fun unsafePoolFallsBackToMaiaWithoutPenalty() {
        val result = blend(mapOf("e2e3" to 0.9f), listOf(
            FusionCandidate("e2e4", cp = 100), FusionCandidate("e2e3", cp = 0)
        ))
        assertTrue(result.usedMaiaFallback)
        assertEquals("e2e3", result.ranked.single().move)
        assertFalse(result.ranked.single().safe)
        assertEquals(kotlin.math.ln(0.9f.toDouble()), result.ranked.single().blendScore, 1e-9)
    }

    @Test fun weightZeroIncludesUnsearchedPlausibleMovesWithoutFallbackFlag() {
        val result = blend(mapOf("e2e3" to 0.9f, "e2e4" to 0.8f), emptyList(),
            FusionAlphaOptions(stockfishWeight = 0, personalVariation = 0))
        assertEquals(2, result.ranked.size)
        assertFalse(result.usedMaiaFallback)
        assertNull(result.ranked.first().cp)
    }

    @Test fun plausibilityAndSafetyUseObjectiveRoot() {
        val result = blend(mapOf("e2e3" to 0.9f, "e2e4" to 0.1f), listOf(
            FusionCandidate("e2e4", cp = 100), FusionCandidate("e2e3", cp = 90)
        ))
        assertEquals(listOf("e2e3"), result.ranked.map { it.move })
        assertFalse(result.usedMaiaFallback)
    }

    @Test fun moveFeaturesRecognizePawnAdvance() {
        val position = ChessBoardEngine.fromFen(fen)
        val moves = ChessBoardEngine.generateLegalMoves(position)
        val features = FusionMoveFeaturesCalc.moveFeatures(fen, moves)
        assertEquals(1.0, features.getValue("e2e4")["advance"], 0.0)
        assertEquals(1.0, features.getValue("e2e4")["central"], 0.0)
    }

    @Test fun rejectsMalformedRank() {
        try {
            FusionBoardMatrix.matrixBoard("4k3/8/8/8/8/8/44/4K3 w - - 0 1")
            fail("Adjacent rank digits must be rejected")
        } catch (_: InvalidFusionPosition) { }
    }
}
