package com.example.ui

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
}
