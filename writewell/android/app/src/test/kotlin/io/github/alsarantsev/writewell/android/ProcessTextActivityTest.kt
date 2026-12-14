package io.github.alsarantsev.writewell.android

import android.app.Activity
import android.content.Intent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.alsarantsev.writewell.core.AppSettings
import io.github.alsarantsev.writewell.core.CheckEngine
import io.github.alsarantsev.writewell.core.EngineProvider
import io.github.alsarantsev.writewell.core.EngineResult
import io.github.alsarantsev.writewell.core.EngineSource
import io.github.alsarantsev.writewell.core.IssueCategory
import io.github.alsarantsev.writewell.core.Rewriter
import io.github.alsarantsev.writewell.core.Suggestion
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI smoke tests for the sheet that opens from the text-selection menu and the Share menu. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class ProcessTextActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app: WriteWellApp get() = ApplicationProvider.getApplicationContext()

    @Before
    fun useOfflineEngines() {
        app.engines = FakeEngines
        app.settings.update(AppSettings())
    }

    @Test
    fun selectionMenu_acceptAllThenReplace_returnsCorrectedText() {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT)
            .setClass(app, ProcessTextActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, SAMPLE)

        ActivityScenario.launchActivityForResult<ProcessTextActivity>(intent).use { scenario ->
            compose.waitUntilAtLeastOneExists(hasText("Accept all (2)"), 5_000)
            compose.onAllNodesWithText("Spelling mistake").assertCountEquals(1)
            compose.onNodeWithText("Subject-verb agreement").assertExists()

            compose.onNodeWithText("Accept all (2)").performClick()
            compose.waitUntilAtLeastOneExists(hasText("All done"), 5_000)
            compose.onNodeWithText("Replace").performClick()

            val result = scenario.result
            assertEquals(Activity.RESULT_OK, result.resultCode)
            assertEquals(FIXED, result.resultData.getStringExtra(Intent.EXTRA_PROCESS_TEXT))
        }
    }

    @Test
    fun selectionMenu_readOnlyText_offersCopyButNotReplace() {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT)
            .setClass(app, ProcessTextActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, SAMPLE)
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)

        ActivityScenario.launch<ProcessTextActivity>(intent).use {
            compose.waitUntilAtLeastOneExists(hasText("2 suggestions"), 5_000)
            compose.onNodeWithText("This text can't be edited", substring = true).assertExists()
            compose.onNodeWithText("Copy").assertExists()
            compose.onNodeWithText("Replace").assertDoesNotExist()
        }
    }

    @Test
    fun shareMenu_checksSharedText() {
        val intent = Intent(Intent.ACTION_SEND)
            .setClass(app, ProcessTextActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, SAMPLE)

        ActivityScenario.launch<ProcessTextActivity>(intent).use {
            compose.waitUntilAtLeastOneExists(hasText("2 suggestions"), 5_000)
            compose.onAllNodesWithText("Accept", useUnmergedTree = true).assertCountEquals(2) // one per card
            compose.onNodeWithText("Replace").assertDoesNotExist()
        }
    }

    @Test
    fun cleanText_showsNoIssues_andReplaceStaysDisabled() {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT)
            .setClass(app, ProcessTextActivity::class.java)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, "Nothing to fix here.")

        ActivityScenario.launch<ProcessTextActivity>(intent).use {
            compose.waitUntilAtLeastOneExists(hasText("No issues found"), 5_000)
            compose.onNodeWithText("Replace").assertIsNotEnabled()
        }
    }

    companion object {
        const val SAMPLE = "She have a libary card."
        const val FIXED = "She has a library card."
    }
}

/** Offline engine with fixed results, so tests don't need the network. */
object FakeEngines : EngineProvider {
    private val engine = object : CheckEngine {
        override val source = EngineSource.LANGUAGE_TOOL
        override suspend fun check(text: String, settings: AppSettings): EngineResult {
            fun s(id: String, cat: IssueCategory, original: String, fix: String, title: String): Suggestion? {
                val i = text.indexOf(original)
                return if (i < 0) null else Suggestion(id, cat, i, i + original.length, original, listOf(fix), title, "Test explanation.", source)
            }
            return EngineResult(
                source,
                listOfNotNull(
                    s("g1", IssueCategory.GRAMMAR, "have", "has", "Subject-verb agreement"),
                    s("s1", IssueCategory.SPELLING, "libary", "library", "Spelling mistake"),
                ),
                language = "English",
            )
        }
    }

    override fun engines(settings: AppSettings): List<CheckEngine> = listOf(engine)
    override fun rewriter(settings: AppSettings): Rewriter? = null
}
