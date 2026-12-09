package com.example.maia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FusionPolicyTest {
    @Test fun singleMoveDisplayFallbackIsNotFusionPolicy() {
        val fallback = MaiaPrediction.Ready("e2e4", 0.8f)
        assertTrue(fallback.fusionPolicy(setOf("e2e4")).isEmpty())
    }

    @Test fun fusionPolicyKeepsOnlyPositiveFiniteLegalUniqueEntries() {
        val moves = listOf(MaiaPolicyMove("e2e4", .7f), MaiaPolicyMove("e2e4", .2f),
            MaiaPolicyMove("d2d4", Float.NaN), MaiaPolicyMove("g1f3", 0f), MaiaPolicyMove("a2a3", .3f))
        val result = MaiaPrediction.Ready("e2e4", .7f, moves, hasPolicy = true)
        assertEquals(listOf(moves.first()), result.fusionPolicy(setOf("e2e4", "d2d4", "g1f3")))
    }
}
