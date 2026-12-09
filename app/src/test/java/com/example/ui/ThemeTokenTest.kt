package com.example.ui

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.AcasAppThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTokenTest {
    @Test fun cardHairlineFollowsEachPalette() {
        assertTrue(AcasAppThemes.isNotEmpty())
        for (palette in AcasAppThemes) {
            val expected = if (palette.isDark) palette.outlineSubtle else Color(0x140F172A)
            assertEquals(palette.id, expected, palette.cardHairline)
        }
    }

    @Test fun paletteIdsAreUnique() {
        assertEquals(AcasAppThemes.size, AcasAppThemes.map { it.id }.toSet().size)
    }
}
