package com.example.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the real activity and major screens, including recreation. */
@RunWith(AndroidJUnit4::class)
class AppNavigationSmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun majorTabsRemainUsableAcrossActivityRecreation() {
        fun visitTabs() {
            for (tag in listOf("nav_tab_live", "nav_tab_engines", "nav_tab_tools", "nav_tab_board")) {
                compose.onNodeWithTag(tag).assertExists().performClick()
                compose.waitForIdle()
            }
        }
        // Give persisted settings, TTS and the initial engine search time to initialize.
        Thread.sleep(5000)
        visitTabs()
        compose.activityRule.scenario.recreate()
        compose.waitForIdle()
        Thread.sleep(3000)
        visitTabs()
    }
}
