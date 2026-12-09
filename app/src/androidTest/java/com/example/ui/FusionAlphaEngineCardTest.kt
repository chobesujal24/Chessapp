package com.example.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.chess.FusionAlphaOptions
import com.example.ui.theme.AcasMobileTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FusionAlphaEngineCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cardCanBeSelectedWithoutAConfiguredModelAndExplainsRequirement() {
        var selected by mutableStateOf(false)
        var expanded by mutableStateOf(false)
        var cleared = false
        compose.setContent {
            AcasMobileTheme(appThemeId = "deep_tide") {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    FusionAlphaEngineCard(selected, false, expanded, FusionAlphaOptions(),
                        onToggleExpand = { expanded = !expanded }, onSelect = { selected = it }, onUpdate = {},
                        onClearHash = { cleared = true })
                }
            }
        }
        compose.onNodeWithText("Fusion α").assertIsDisplayed().performClick()
        compose.onNodeWithText("Fusion α settings").assertExists()
        compose.onNodeWithText("Select a Maia 3 model in Neural Maia to enable suggestions").assertExists()
        compose.onNodeWithTag("fusion_clear_hash").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(cleared) }
        compose.onNodeWithTag("fusion_alpha_toggle").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(selected) }
    }
}
