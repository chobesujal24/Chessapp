package com.example.coach

import com.example.data.VoiceAdvancedConfig
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.appThemeById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VoiceAndThemeRegressionTest {
    @Test fun neuralSpeakerChoiceRoundTripsAndOldSettingsUseCoachVoice() {
        assertEquals(7, VoiceAdvancedConfig.fromJson(VoiceAdvancedConfig(neuralSpeakerId = 7).toJson().toString()).neuralSpeakerId)
        assertEquals(-1, VoiceAdvancedConfig.fromJson("{}").neuralSpeakerId)
        assertEquals(10, VoiceAdvancedConfig.fromJson("{\"neuralSpeakerId\":99}").neuralSpeakerId)
    }

    @Test fun boardThemeIdsRemainUniqueAndExistingIcySeaSelectionSurvives() {
        assertEquals(AcasBoardThemes.size, AcasBoardThemes.map { it.id }.distinct().size)
        assertEquals("Icy Sea", AcasBoardThemes.single { it.id == "icy_sea" }.displayName)
        assertTrue(AcasBoardThemes.any { it.id == "tournament_green" })
        assertTrue(appThemeById("midnight_velvet").isDark)
    }

    @Test fun fictionalCoachIdsAreStableAndSpeakersAreValid() {
        val coaches = Lfm3ChessCoach().personas
        assertEquals(6, coaches.map { it.id }.distinct().size)
        assertTrue(coaches.all { it.neuralSpeakerId in 0..10 })
        assertTrue(coaches.any { it.id == "coach_danny" })
    }
}
