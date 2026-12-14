package io.github.alsarantsev.writewell.android

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.alsarantsev.writewell.core.AppSettings
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI smoke tests for the app's own screen (setup, check, settings). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class MainActivityTest {

    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun useOfflineEngines() {
        val app: WriteWellApp = ApplicationProvider.getApplicationContext()
        app.engines = FakeEngines
        app.settings.update(AppSettings())
    }

    @Test
    fun startScreen_explainsSelectionMenu() {
        compose.onNodeWithText("then Check writing", substring = true).assertExists()
    }

    @Test
    fun settingsTab_showsBothEngines() {
        compose.onNodeWithText("Settings").performClick()
        compose.onNodeWithText("AI checks with Claude").assertExists()
        compose.onNodeWithText("Free checks with LanguageTool").assertExists()
    }

    @Test
    fun checkTab_checksTypedText() {
        compose.onNode(hasText("Check") and hasClickAction()).performClick() // the tab
        compose.onNode(hasSetTextAction()).performTextInput(ProcessTextActivityTest.SAMPLE)
        compose.onAllNodes(hasText("Check") and hasClickAction()).let { it[it.fetchSemanticsNodes().size - 1] }.performClick()
        compose.waitUntilAtLeastOneExists(hasText("2 suggestions"), 5_000)
    }
}
