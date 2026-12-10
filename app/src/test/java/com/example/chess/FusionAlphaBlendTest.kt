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
        assertEquals(32, options.hashMb)
        assertEquals(10, options.moveOverheadMs)
        assertTrue(options.showWdl)
        assertEquals(512, options.copy(hashMb = 999).clamped().hashMb)
        assertEquals(0, options.copy(moveOverheadMs = -1).clamped().moveOverheadMs)
        assertEquals(95, options.copy(stockfishWeight = 100).clamped().stockfishWeight)
        assertEquals(0, options.copy(maxCentipawnLoss = -1).clamped().maxCentipawnLoss)
        assertEquals(11, FUSION_PERSONALITIES.size)
    }

    @Test fun maiaWaitHonorsRemainingMovetimeAndClockSearches() {
        assertEquals(10000L, FusionBlender.maiaWaitAfterSearch(10000, null, 500))
        assertEquals(150L, FusionBlender.maiaWaitAfterSearch(10000, 500, 350))
        assertEquals(0L, FusionBlender.maiaWaitAfterSearch(10000, 500, 600))
        assertEquals(0L, FusionBlender.maiaWaitAfterSearch(10000, null, 1, clockLimited = true))
        val fallback = FusionBlender.fusionBaseProfile(emptyList())
        assertEquals(450, FusionBlender.fusionMoveTime(fallback) ?: -1)
        // A 450 ms internal SF budget must not erase the outer untimed analysis wait.
        assertEquals(10000L, FusionBlender.maiaWaitForAnalysis(10000))
        assertEquals(1000L, FusionBlender.maiaWaitForAnalysis(1))
        assertEquals(30000L, FusionBlender.maiaWaitForAnalysis(99999))
        assertNull(FusionBlender.fusionMoveTime(fallback.copy(searchNodes = 1000, moveTimeMs = 0)))
    }

    @Test fun fusionSearchUsesFullStrengthAndOnlyChangesEnabledNativeProfiles() {
        val native = EngineProfile(id = "native", name = "native", kind = EngineKind.NATIVE_STOCKFISH_UCI,
            multiPv = 3, skillLevel = 5, limitStrength = true)
        val fusion = FusionBlender.fusionSearchProfile(native, FusionAlphaOptions(), 20)
        assertEquals(16, fusion.multiPv)
        assertEquals(20, fusion.skillLevel)
        assertFalse(fusion.limitStrength)
        assertEquals(20, FusionBlender.fusionSearchProfile(native, FusionAlphaOptions(stockfishWeight = 0), 20).multiPv)
        assertEquals(7, FusionBlender.fusionSearchProfile(native, FusionAlphaOptions(), 7).multiPv)
        val disabled = native.copy(enabled = false)
        assertEquals(disabled, FusionBlender.fusionSearchProfile(disabled, FusionAlphaOptions(), 20))
        val external = native.copy(kind = EngineKind.EXTERNAL_WS)
        assertEquals(external, FusionBlender.fusionSearchProfile(external, FusionAlphaOptions(), 20))
    }

    @Test fun fusionNeverReusesArrowModeOrWrongEloPolicy() {
        val options = FusionAlphaOptions()
        assertFalse(FusionBlender.fusionCacheMatches(options, null, null))
        assertFalse(FusionBlender.fusionCacheMatches(options, 1500, 1500))
        assertTrue(FusionBlender.fusionCacheMatches(options, 2600, 1500))
    }

    @Test fun identityMatchesUpstreamJavascriptVectors() {
        assertEquals(0.3950773417018354, FusionIdentity.seededValue(1, "style:defense"), 0.0)
        assertEquals(0.07953424123115838, FusionIdentity.seededValue(Int.MAX_VALUE, "sample:gate:abc"), 0.0)
    }

    @Test fun restrictedFusionNeverRanksAnotherPieceOrFallsBackToRawStockfish() {
        val allowed = setOf("e2e3", "e2e4")
        val result = FusionBlender.blendAlpha(FusionAlphaOptions(personalVariation = 0), allowed,
            mapOf("e2e3" to 0.6f, "d2d4" to 0.9f),
            listOf(FusionCandidate("e2e3", cp = 10), FusionCandidate("d2d4", cp = 100)),
            emptyMap(), 1, fen)
        assertTrue(result.ranked.all { it.move in allowed })
        val absent = FusionBlender.blendAlpha(FusionAlphaOptions(), allowed, emptyMap(),
            listOf(FusionCandidate("e2e4", cp = 100)), emptyMap(), 1, fen)
        assertTrue(absent.ranked.isEmpty())
    }

    @Test fun noPolicyNeverReturnsStockfish() {
        val result = blend(emptyMap(), listOf(FusionCandidate("e2e4", cp = 100)))
        assertTrue(result.ranked.isEmpty())
        assertNotNull(result.unavailableReason)
    }

    @Test fun objectiveSearchLinesStayHiddenUntilFusionRanksThem() {
        val line = PvLine(rank = 1, scoreCp = 100, movesUci = listOf("e2e4"), movesSan = listOf("e4"), bestMoveSpoken = "e4", pvSpoken = listOf("e4"), sourceEngine = "Stockfish")
        val objective = EngineEvaluation(fen = fen, variant = ChessVariant.STANDARD, depth = 4,
            nodesEvaluated = 10, scoreCpWhite = 100, pvLines = listOf(line),
            maiaPredictionUci = "d2d4", maiaPredictionSan = "d4", maiaConfidence = .7f,
            opponentReplyUci = "e7e5", opponentReplySan = "e5", premoveUci = "g1f3",
            premoveSan = "Nf3", premoveSpoken = "knight f3", premoveConfidence = .9f,
            premoveIsSafe = true, premoveReason = "raw", opponentThreatSpoken = "raw")
        val held = FusionBlender.holdFusionObjective(objective)
        assertTrue(held.pvLines.isEmpty())
        assertEquals(listOf(line), held.fusionObjectiveLines)
        assertNull(held.maiaPredictionUci)
        assertNull(held.opponentReplyUci)
        assertNull(held.premoveUci)
        assertFalse(held.premoveIsSafe)
        assertEquals("", held.opponentThreatSpoken)
        assertEquals(100, held.scoreCpWhite)
        val noPolicy = blend(emptyMap(), listOf(FusionCandidate("e2e4", cp = 100)))
        assertTrue(FusionBlender.fusionPvLines(noPolicy, held.fusionObjectiveLines, fen).isEmpty())
        val switched = FusionBlender.suppressForeignFusionLines(objective, fusionEnabled = true)
        assertTrue(switched.pvLines.isEmpty())
        assertTrue(switched.fusionObjectiveLines.isEmpty())
        assertNull(switched.maiaPredictionUci)
        val oldArrowOnly = objective.copy(pvLines = emptyList())
        assertNull(FusionBlender.suppressForeignFusionLines(oldArrowOnly, true).maiaPredictionUci)
        assertEquals(objective, FusionBlender.suppressForeignFusionLines(objective, fusionEnabled = false))
        val wasm = objective.copy(activeEngineNames = listOf(FusionStockfishClient.ENGINE_NAME))
        assertEquals(wasm, FusionBlender.suppressForeignFusionLines(wasm, fusionEnabled = true))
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

    @Test fun mixedRankingAppliesPenaltyAndCanDisableSafety() {
        val result = blend(mapOf("e2e3" to 0.8f, "e2e4" to 0.7f), listOf(
            FusionCandidate("e2e4", cp = 100), FusionCandidate("e2e3", cp = 0)
        ), FusionAlphaOptions(tacticalSafety = false, personalVariation = 0))
        val e3 = result.ranked.first { it.move == "e2e3" }
        assertEquals(kotlin.math.ln(0.8f.toDouble()) - 1.5, e3.blendScore, 1e-9)
        assertFalse(result.usedMaiaFallback)
        assertEquals("e2e4", result.ranked.first().move)
    }

    @Test fun mateRootOnlyAllowsExactlyMatchingMateWithSafetyEnabled() {
        val result = blend(mapOf("e2e3" to 0.8f, "e2e4" to 0.7f), listOf(
            FusionCandidate("e2e4", mate = 2), FusionCandidate("e2e3", mate = 3)
        ))
        assertEquals(listOf("e2e4"), result.ranked.map { it.move })
        assertFalse(result.usedMaiaFallback)
    }

    @Test fun individualStyleAndPersonalityBonusesAreBounded() {
        val features = FusionMoveFeatures(mapOf("check" to 1.0))
        val strong = FusionPersonality("test", 1.0, 1.0, mapOf("check" to 10.0))
        assertEquals(2.0, FusionMoveFeaturesCalc.personalityAdjustment(features, strong, 200, mapOf("check" to 10.0)), 0.0)
        val neutral = fusionPersonality("Balanced")
        assertEquals(-0.5, FusionMoveFeaturesCalc.personalityAdjustment(features, neutral, 100, mapOf("check" to -10.0)), 0.0)
    }

    @Test fun unsearchedPolicyFallbackDoesNotDisplayInventedZeroScore() {
        val result = blend(mapOf("e2e3" to 0.9f), listOf(FusionCandidate("e2e4", cp = 100)))
        val lines = FusionBlender.fusionPvLines(result, emptyList(), fen)
        assertEquals(1, lines.size)
        assertFalse(lines.single().scoreAvailable)
        assertEquals("90%", lines.single().formattedScore)
    }

    @Test fun legalCastlingAndDevelopmentFeaturesAreRecognized() {
        val castleFen = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"
        val castleMoves = ChessBoardEngine.generateLegalMoves(ChessBoardEngine.fromFen(castleFen))
        val features = FusionMoveFeaturesCalc.moveFeatures(castleFen, castleMoves)
        assertEquals(1.0, features.getValue("e1g1")["castle"], 0.0)
        val start = ChessBoardEngine.initialPosition()
        val development = FusionMoveFeaturesCalc.moveFeatures(start.toFen(), ChessBoardEngine.generateLegalMoves(start))
        assertEquals(1.0, development.getValue("g1f3")["development"], 0.0)
    }

    @Test fun invalidPolicyValuesAreNeverEligible() {
        val invalid = blend(mapOf("e2e3" to Float.NaN, "e2e4" to 0f),
            listOf(FusionCandidate("e2e3", cp = 100)))
        assertTrue(invalid.isEmpty)
        assertNotNull(invalid.unavailableReason)
    }

    @Test fun rootMateVetoFallsBackWhenNoPlausibleExactMateExists() {
        val result = blend(mapOf("e2e3" to 0.9f), listOf(
            FusionCandidate("e2e4", mate = 2), FusionCandidate("e2e3", mate = 3)))
        assertTrue(result.usedMaiaFallback)
        assertFalse(result.ranked.single().safe)
        assertEquals(3, result.ranked.single().mate!!)
    }

    @Test fun captureQueenTradeAndCheckFeaturesMatchPosition() {
        val positionFen = "4k3/8/8/4q3/3Q4/8/8/4K3 w - - 0 4"
        val position = ChessBoardEngine.fromFen(positionFen)
        val features = FusionMoveFeaturesCalc.moveFeatures(positionFen, ChessBoardEngine.generateLegalMoves(position))
        val trade = features.getValue("d4e5")
        assertEquals(1.0, trade["capture"], 0.0)
        assertEquals(1.0, trade["queenTrade"], 0.0)
        assertEquals(1.0, trade["earlyQueen"], 0.0)
        assertEquals(1.0, trade["check"], 0.0)
        assertEquals(1.0, trade["exchange"], 0.0)
    }

    @Test fun sampledOutputIsDeterministicForSeedAndFirstFourFenFields() {
        val options = FusionAlphaOptions(stockfishWeight = 0, personalVariation = 0, randomness = 100, topP = 100)
        fun sample(position: String) = FusionBlender.blendAlpha(options, legal,
            mapOf("e2e3" to 0.55f, "e2e4" to 0.45f), emptyList(), emptyMap(), 42, position, sample = true)
        assertEquals(sample(fen).ranked.map { it.move }, sample("4k3/8/8/8/8/8/4P3/4K3 w - - 17 9").ranked.map { it.move })
    }

    @Test fun mixedRankingAndSampleMatchUpstreamVector() {
        // Golden values from A.C.A.S blend.js, options.js and identity.js at 95c0d0014d6c.
        val options = FusionAlphaOptions(personality = "Aggressive", tacticalSafety = false,
            randomness = 100, topP = 100)
        val result = FusionBlender.blendAlpha(options, legal, mapOf("e2e3" to .6f, "e2e4" to .4f),
            listOf(FusionCandidate("e2e3", cp = 0), FusionCandidate("e2e4", cp = 60)),
            mapOf("e2e3" to FusionMoveFeatures(mapOf("advance" to .5)),
                  "e2e4" to FusionMoveFeatures(mapOf("advance" to 1.0, "central" to 1.0))),
            identitySeed = 42, fen = fen, sample = true)
        assertEquals(listOf("e2e3", "e2e4"), result.ranked.map { it.move })
        assertEquals(-1.145935498462213, result.ranked[0].blendScore, 1e-7)
        assertEquals(0.34035824746237175, result.ranked[0].blendProbability, 1e-7)
        assertEquals(-0.4842373418935828, result.ranked[1].blendScore, 1e-7)
    }

    @Test fun moveFeaturesRecognizePawnAdvance() {
        val position = ChessBoardEngine.fromFen(fen)
        val moves = ChessBoardEngine.generateLegalMoves(position)
        val features = FusionMoveFeaturesCalc.moveFeatures(fen, moves)
        assertEquals(1.0, features.getValue("e2e4")["advance"], 0.0)
        assertEquals(1.0, features.getValue("e2e4")["central"], 0.0)
    }

    @Test fun personalityFeaturesMatchUpstreamForCastleAndCaptures() {
        // Golden vectors from Psyyke/A.C.A.S personality.js at 95c0d0014d6c.
        val sourceFen = "r3k2r/ppp2ppp/2n5/3qp3/3P4/2N5/PPP2PPP/R2QK2R w KQkq - 0 10"
        val position = ChessBoardEngine.fromFen(sourceFen)
        val features = FusionMoveFeaturesCalc.moveFeatures(sourceFen, ChessBoardEngine.generateLegalMoves(position))
        val castle = features.getValue("e1g1")
        assertEquals(1.0, castle["castle"], 0.0)
        assertEquals(-0.23655913978494625, castle["kingSafety"], 1e-12)
        assertEquals(0.7096774193548387, castle["shelter"], 1e-12)
        assertEquals(0.15, castle["rescue"], 1e-12)
        val capture = features.getValue("c3d5")
        assertEquals(1.0, capture["capture"], 0.0)
        assertEquals(1.0 / 3.0, capture["exchange"], 1e-12)
        assertEquals(0.25, capture["rescue"], 1e-12)
        val pawn = features.getValue("d4e5")
        assertEquals(0.5, pawn["pawnStorm"], 1e-12)
        assertEquals(-0.4731182795698925, pawn["kingSafety"], 1e-12)
        assertEquals(-0.6, pawn["rescue"], 1e-12)
    }

    @Test fun rejectsMalformedRank() {
        try {
            FusionBoardMatrix.matrixBoard("4k3/8/8/8/8/8/44/4K3 w - - 0 1")
            fail("Adjacent rank digits must be rejected")
        } catch (_: InvalidFusionPosition) { }
    }
}
