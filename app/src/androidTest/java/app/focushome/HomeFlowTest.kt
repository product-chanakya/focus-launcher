package app.focushome

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeFlowTest {
    init {
        Shell.resetSettings()
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitText(text: String, timeout: Long = 10_000) =
        rule.waitUntil(timeout) { rule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Before fun grant() {
        Shell.run("appops set app.focushome GET_USAGE_STATS allow")
    }

    @Test fun homeShowsFocusPromptAndButtons() {
        waitText("What's your one focus today?")
        rule.onNodeWithText("All apps").assertExists()
        rule.onNodeWithText("Insights").assertExists()
        rule.onNodeWithText("Setup").assertExists()
    }

    @Test fun settingFocusShowsIt() {
        waitText("What's your one focus today?")
        rule.onNode(hasSetTextAction()).performTextInput("Ship the launcher")
        rule.onNodeWithText("Set focus").performClick()
        waitText("Focus today")
        waitText("Ship the launcher")
        val saved = Shell.waitFor { runBlocking { Shell.app.prefs.settings.first() }.focusLine == "Ship the launcher" }
        assertTrue("Focus line was not saved", saved)
    }

    @Test fun usageAccessShowsBudgetBar() {
        rule.activityRule.scenario.recreate()
        waitText("today", 15_000)
        rule.onNodeWithText("of 3h today", substring = true).assertExists()
    }

    @Test fun eachScreenOpens() {
        waitText("All apps")
        rule.onNodeWithText("All apps").performClick()
        waitText("Search apps")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        waitText("Insights")
        rule.onNodeWithText("Insights").performClick()
        waitText("Last 7 days", 15_000)
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        waitText("Setup")
        rule.onNodeWithText("Setup").performClick()
        waitText("Hold notifications for digests")
    }

    @Test fun pinAnAppFromAllApps() {
        waitText("All apps")
        rule.onNodeWithText("All apps").performClick()
        waitText("Search apps")
        rule.onNode(hasSetTextAction()).performTextInput("Settings")
        waitText("Settings")
        rule.onNode(hasText("Settings") and !hasSetTextAction()).performTouchInput { longClick() }
        waitText("Pin to home")
        rule.onNodeWithText("Pin to home").performClick()
        val pinned = Shell.waitFor { runBlocking { Shell.app.prefs.settings.first() }.pinned.contains("com.android.settings") }
        assertTrue("Settings was not pinned", pinned)
    }
}
