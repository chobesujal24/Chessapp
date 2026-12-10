package com.example.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.theme.AcasMobileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class QueuedPremoveControlTest {
    @get:Rule val compose = createComposeRule()

    @Test fun premoveCanBeCancelledFromTheBoardToolbar() {
        var cancellations = 0
        compose.setContent {
            AcasMobileTheme(appThemeId = "deep_tide") {
                QueuedPremoveControl("e2e4") { cancellations++ }
            }
        }
        compose.onNodeWithText("Premove Armed: E2E4").assertIsDisplayed()
        compose.onNodeWithContentDescription("Cancel Premove").performClick()
        compose.runOnIdle { assertEquals(1, cancellations) }
    }
}
