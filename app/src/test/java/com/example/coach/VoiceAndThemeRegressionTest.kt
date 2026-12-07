package com.example.coach

import com.example.data.VoiceAdvancedConfig
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.appThemeById
import com.example.ui.theme.AcasAppThemes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VoiceAndThemeRegressionTest {
    @Test fun brokenSystemTtsDoesNotPreventStartup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = StreamingVoiceEngine(context) { _, _ -> throw IllegalStateException("TTS unavailable") }
        assertTrue(engine.activeVoiceBackend.value.contains("unavailable"))
        engine.applyConfig(VoiceAdvancedConfig(), "en")
        assertTrue(engine.activeVoiceBackend.value.contains("unavailable"))
        engine.testSystemVoice("Hello")
        assertTrue(engine.activeVoiceBackend.value.contains("not ready"))
        engine.shutdown()
    }

    @Test fun neuralSpeakerChoiceRoundTripsAndOldSettingsUseCoachVoice() {
        assertEquals(7, VoiceAdvancedConfig.fromJson(VoiceAdvancedConfig(neuralSpeakerId = 7).toJson().toString()).neuralSpeakerId)
        assertEquals(-1, VoiceAdvancedConfig.fromJson("{}").neuralSpeakerId)
        assertEquals(10, VoiceAdvancedConfig.fromJson("""{"neuralSpeakerId":99}""").neuralSpeakerId)
    }

    @Test fun boardThemeIdsRemainUniqueAndExistingIcySeaSelectionSurvives() {
        assertEquals(AcasBoardThemes.size, AcasBoardThemes.map { it.id }.distinct().size)
        assertEquals("Icy Sea", AcasBoardThemes.single { it.id == "icy_sea" }.displayName)
        assertTrue(AcasBoardThemes.any { it.id == "tournament_green" })
        assertTrue(appThemeById("midnight_velvet").isDark)
    }

    @Test fun themeIdsAreStableAndPrimaryButtonsAreReadable() {
        assertEquals(AcasAppThemes.size, AcasAppThemes.map { it.id }.distinct().size)
        assertTrue(appThemeById("deep_tide").isDark)
        assertEquals("Matte Midnight", appThemeById("deep_tide").displayName)
        assertTrue(appThemeById("midnight_velvet").isDark)
        listOf("soft_pastel_light", "deep_tide").forEach { id ->
            val palette = appThemeById(id)
            assertTrue("$id primary contrast", contrast(palette.accentPrimary, palette.onAccent) >= 4.5f)
            assertTrue("$id text contrast", contrast(palette.surface, palette.textPrimary) >= 4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val first = a.luminance()
        val second = b.luminance()
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }

    @Test fun fictionalCoachIdsAreStableAndSpeakersAreValid() {
        val coaches = Lfm3ChessCoach().personas
        assertEquals(6, coaches.map { it.id }.distinct().size)
        assertTrue(coaches.all { it.neuralSpeakerId in 0..10 })
        assertTrue(coaches.any { it.id == "coach_danny" })
    }
}
