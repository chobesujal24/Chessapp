package com.example.ui

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.activity.ComponentActivity
import com.example.maia.MaiaWebView
import com.example.ui.theme.AcasMobileTheme
import com.example.viewmodel.AcasMainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DoppelMaiaEmbeddingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun webViews(view: View): List<WebView> =
        (if (view is WebView) listOf(view) else emptyList()) +
            (if (view is ViewGroup) (0 until view.childCount).flatMap { webViews(view.getChildAt(it)) } else emptyList())

    @Test fun trainerLivesInTabAndIsRemovedWhenSwitchingProfiles() {
        val activity = compose.activity
        val model = ViewModelProvider(activity)[AcasMainViewModel::class.java]
        compose.runOnUiThread { model.requestToolsSubTab("doppelmaia") }
        compose.setContent { AcasMobileTheme(appThemeId = "deep_tide") { AcasToolsScreen(model) {} } }
        compose.waitUntil(30_000) {
            compose.onAllNodes(androidx.compose.ui.test.hasTestTag("doppelmaia_trainer")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("doppelmaia_trainer").assertExists()
        compose.waitUntil(30_000) {
            var loaded = false
            compose.runOnUiThread { loaded = webViews(activity.window.decorView).any { it.url == MaiaWebView.TRAINER } }
            loaded
        }
        assertEquals(ComponentActivity::class.java, activity.javaClass)
        compose.onNodeWithTag("doppelmaia_heuristic_tab").performClick()
        compose.onNodeWithTag("doppelmaia_trainer").assertDoesNotExist()
        compose.onNodeWithTag("doppelmaia_neural_tab").performClick()
        compose.onNodeWithTag("doppelmaia_trainer").assertExists()
        compose.runOnIdle { assertTrue(webViews(activity.window.decorView).any { it.parent != null }) }
    }
    @Test fun invalidFenDoesNotReplaceStudioPosition() {
        val model = ViewModelProvider(compose.activity)[AcasMainViewModel::class.java]
        compose.runOnUiThread {
            val before = model.studioState.value.position.toFen()
            assertFalse(model.loadFenIntoStudio("not a fen"))
            assertEquals(before, model.studioState.value.position.toFen())
            assertTrue(model.statusBanner.value.orEmpty().contains("Invalid FEN"))
        }
    }

}
