package com.example.ui

import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.ui.components.StudioActionButton
import com.example.ui.theme.AcasMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class StudioActionButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun actionIsClickableAndDisabledActionIsNot() {
        var clicks = 0
        compose.setContent {
            AcasMobileTheme(appThemeId = "deep_tide") {
              Column {
                StudioActionButton(onClick = { clicks++ }, modifier = Modifier.testTag("enabled"), primary = true) {
                    Text("Apply")
                }
                StudioActionButton(onClick = { clicks++ }, modifier = Modifier.testTag("disabled"), enabled = false) {
                    Text("Unavailable")
                }
              }
            }
        }
        compose.onNodeWithTag("enabled").assertIsEnabled().performClick()
        compose.onNodeWithTag("disabled").assertIsNotEnabled()
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}
