package com.example.ui

import android.graphics.BitmapFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.example.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AcasBoardThemes
import com.example.ui.theme.AcasMobileTheme
import org.junit.Rule
import org.junit.Test

class BoardThemeGalleryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun customBoardLoadsOnlyAppPrivateApprovedFiles() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = java.io.File(context.filesDir, "custom_board").apply { mkdirs() }
        val target = java.io.File(directory, "board_test.webp")
        val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        @Suppress("DEPRECATION")
        target.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.WEBP, 100, it) }
        bitmap.recycle()
        try {
            assertTrue(BoardTextureAtlas.fullBoardImage(context, "custom_image", target.name) != null)
            assertTrue(BoardTextureAtlas.fullBoardImage(context, "custom_image", "../board_test.webp") == null)
            assertTrue(BoardTextureAtlas.fullBoardImage(context, "club_green", target.name) == null)
        } finally { target.delete() }
    }

    @Test fun suppliedIcyBoardKeepsItsOriginalPixels() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.board_icy_sea)
        assertEquals(1600, bitmap.width)
        assertEquals(1600, bitmap.height)
        assertEquals(android.graphics.Color.rgb(204, 218, 224), bitmap.getPixel(100, 100))
        assertEquals(android.graphics.Color.rgb(128, 161, 181), bitmap.getPixel(300, 100))
    }

    @Test fun frostTileHasVariationAndSeamlessEdges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.btex_frost)
        var min = 255
        var max = 0
        for (y in 0 until bitmap.height) {
            assertEquals(bitmap.getPixel(0, y), bitmap.getPixel(bitmap.width - 1, y))
            for (x in 0 until bitmap.width) {
                val red = (bitmap.getPixel(x, y) shr 16) and 255
                min = minOf(min, red)
                max = maxOf(max, red)
            }
        }
        for (x in 0 until bitmap.width) {
            assertEquals(bitmap.getPixel(x, 0), bitmap.getPixel(x, bitmap.height - 1))
        }
        assertTrue("frost texture must not be flat", max - min >= 20)
    }

    @Test fun namesAndSelectionRemainAccessibleOnNarrowGallery() {
        val first = AcasBoardThemes.first()
        val second = AcasBoardThemes.first { it.category == first.category && it.id != first.id }
        var selected by mutableStateOf(first.id)
        compose.setContent {
            AcasMobileTheme(appThemeId = "deep_tide") {
                Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
                    BoardThemeGallery(selectedId = selected, onSelect = { selected = it })
                }
            }
        }
        compose.onNodeWithTag("board_theme_swatch_${first.id}").performScrollTo().assertIsSelected().assertWidthIsAtLeast(48.dp)
        compose.onNodeWithContentDescription(first.displayName).assertExists()
        compose.onNodeWithTag("board_theme_swatch_${second.id}").performScrollTo().assertIsNotSelected().performClick()
        compose.onNodeWithTag("board_theme_swatch_${second.id}").assertIsSelected()
    }

    @Test fun categoryFilterDoesNotChangeSelectedTheme() {
        val first = AcasBoardThemes.first()
        val stone = AcasBoardThemes.first { it.category == "Stone" }
        var selected by mutableStateOf(first.id)
        compose.setContent {
            AcasMobileTheme(appThemeId = "deep_tide") {
                Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
                    BoardThemeGallery(selectedId = selected, onSelect = { selected = it })
                }
            }
        }
        compose.onNodeWithText("Stone").performScrollTo().performClick()
        compose.onNodeWithTag("board_theme_swatch_${first.id}").assertDoesNotExist()
        compose.onNodeWithTag("board_theme_swatch_${stone.id}").assertExists().performClick()
        compose.onNodeWithText("All").performScrollTo().performClick()
        compose.onNodeWithTag("board_theme_swatch_${stone.id}").performScrollTo().assertIsSelected()
    }
}
