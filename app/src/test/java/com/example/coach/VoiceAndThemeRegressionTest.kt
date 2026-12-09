package com.example.coach

import com.example.data.VoiceAdvancedConfig
import com.example.ui.diagonalSegmentFor
import com.example.ui.surfaceNoise
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.BoardSurfaceStyle
import com.example.ui.theme.PieceVisualStyle
import com.example.ui.theme.appThemeById
import com.example.ui.theme.AcasAppThemes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VoiceAndThemeRegressionTest {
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

    @Test fun everyBoardFinishIsARealMaterialTextureAndIdsRoundTrip() {
        assertEquals(AcasBoardThemes.size, AcasBoardThemes.map { it.id }.distinct().size)
        // The user explicitly asked for materials, not colour swaps: the catalogue must be
        // dominated by textured finishes and cover every surface painter.
        val textured = AcasBoardThemes.filter { it.surfaceStyle != BoardSurfaceStyle.FLAT }
        assertTrue("need a large textured library", textured.size >= 30)
        assertEquals(
            "every BoardSurfaceStyle needs at least one board",
            BoardSurfaceStyle.entries.toSet(),
            AcasBoardThemes.map { it.surfaceStyle }.toSet()
        )
        // Textured boards must ship the accent colours the painter draws with.
        textured.forEach { theme ->
            assertTrue("${theme.id} finish accents", theme.finish != null)
        }
        assertEquals(BoardSurfaceStyle.MARBLE, AcasBoardThemes.single { it.id == "carrara_marble" }.surfaceStyle)
        assertEquals(BoardSurfaceStyle.CORK, AcasBoardThemes.single { it.id == "cork_board" }.surfaceStyle)
        assertEquals(BoardSurfaceStyle.DENIM, AcasBoardThemes.single { it.id == "denim_blue" }.surfaceStyle)
        // Light/dark squares must actually differ so legal-move visibility never collapses.
        AcasBoardThemes.forEach { theme ->
            assertTrue("${theme.id} needs contrast", theme.lightSquare != theme.darkSquare)
        }
    }

    @Test fun everyPieceSetHasAUniqueIdAndStableLookupAliases() {
        val ids = PieceVisualStyle.entries.map { it.id }
        val slugs = PieceVisualStyle.entries.map { it.chessComSlug }
        assertEquals(ids.size, ids.distinct().size)
        assertEquals(slugs.size, slugs.distinct().size)
        assertTrue("material piece library", PieceVisualStyle.entries.size >= 20)
        PieceVisualStyle.entries.forEach { style ->
            assertEquals(style, PieceVisualStyle.fromId(style.id))
            assertEquals(style, PieceVisualStyle.fromId("  ${style.id.uppercase()} "))
        }
        // Settings written by older builds must keep resolving.
        assertEquals(PieceVisualStyle.NEO, PieceVisualStyle.fromId("classic_staunton"))
        assertEquals(PieceVisualStyle.WOOD, PieceVisualStyle.fromId("royal_gold"))
        assertEquals(PieceVisualStyle.ALPHA, PieceVisualStyle.fromId("modern_mono"))
        assertEquals(PieceVisualStyle.METAL, PieceVisualStyle.fromId("tournament_contrast"))
        assertEquals(PieceVisualStyle.NEO, PieceVisualStyle.fromId("definitely_not_a_style"))
        // Every requested material lands on a real enum entry.
        listOf("marble", "chrome", "gold_leaf", "frost_ice", "carbon_fiber", "porcelain", "onyx_gloss")
            .forEach { assertTrue(it, PieceVisualStyle.fromId(it).id == it) }
    }

    @Test fun surfaceNoiseIsDeterministicAndStaysInUnitRange() {
        repeat(64) { seed ->
            val a = surfaceNoise(seed, 11)
            val b = surfaceNoise(seed, 11)
            // Bit-identical: the painter relies on the hash being stable across recompositions.
            assertTrue("noise must be deterministic", a == b)
            assertTrue("noise in 0..1", a >= 0f && a <= 1f)
        }
        // Different squares/salts must not collapse to one value (that would make every square
        // look identical and turn a texture into a flat fill).
        val samples = (0 until 64).map { surfaceNoise(it, 1) }.distinct()
        assertTrue("texture jitter must vary", samples.size > 40)
    }

    @Test fun diagonalStripeClippingStaysInsideTheSquare() {
        // Stripe/denim textures solve their diagonals analytically instead of clipping a Path, so the
        // solver must always produce endpoints on the square edge and never a degenerate segment.
        val side = 100f
        var drawn = 0
        var c = 4f
        while (c < side * 2f) {
            val seg = diagonalSegmentFor(c, side)
            if (seg != null) {
                drawn++
                val (start, end) = seg
                listOf(start, end).forEach { pt ->
                    assertTrue("x in square", pt.x >= -0.001f && pt.x <= side + 0.001f)
                    assertTrue("y in square", pt.y >= -0.001f && pt.y <= side + 0.001f)
                }
                assertTrue("segment must have length", kotlin.math.abs(start.x - end.x) > 0.001f)
            }
            c += 7.5f
        }
        assertTrue("stripes need segments", drawn > 10)
        assertNull("fully outside intercepts draw nothing", diagonalSegmentFor(-10f, side))
        assertNull(diagonalSegmentFor(side * 2f + 10f, side))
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
