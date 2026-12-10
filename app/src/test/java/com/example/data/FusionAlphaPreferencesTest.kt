package com.example.data

import com.example.chess.FusionAlphaOptions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FusionAlphaPreferencesTest {
    @Test fun legacyCpLossMigratesAndIsClamped() {
        assertEquals(75, parseFusionAlpha(null, 75).maxCentipawnLoss)
        assertEquals(1000, parseFusionAlpha(null, 5000).maxCentipawnLoss)
        assertEquals(FusionAlphaOptions(), parseFusionAlpha(null, null))
    }

    @Test fun optionsRoundTripWithoutLosingPersonalization() {
        val options = FusionAlphaOptions(personality = "Tactical", stockfishWeight = 45,
            randomSeed = 2147483647, candidateMoves = 21, tacticalSafety = false,
            maiaWaitMs = 15000, personalVariation = 73, hashMb = 128, moveOverheadMs = 100, showWdl = false)
        assertEquals(options, parseFusionAlpha(fusionAlphaJson(options).toString(), 20))
    }

    @Test fun corruptAndOutOfRangeValuesFallBackSafely() {
        assertEquals(90, parseFusionAlpha("not json", 90).maxCentipawnLoss)
        val value = parseFusionAlpha("""{"stockfishWeight":100,"candidateMoves":999,"maiaWaitMs":5}""", null)
        assertEquals(95, value.stockfishWeight)
        assertEquals(256, value.candidateMoves)
        assertEquals(1000, value.maiaWaitMs)
    }
}
