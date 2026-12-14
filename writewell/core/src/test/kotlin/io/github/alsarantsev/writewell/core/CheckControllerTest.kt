package io.github.alsarantsev.writewell.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CheckControllerTest {

    private class FakeEngine(
        override val source: EngineSource,
        val gate: CompletableDeferred<Unit> = CompletableDeferred(Unit),
        val result: (String) -> EngineResult,
    ) : CheckEngine {
        override suspend fun check(text: String, settings: AppSettings): EngineResult {
            gate.await()
            return result(text)
        }
    }

    private class FakeProvider(val list: List<CheckEngine>, val rewriter: Rewriter? = null) : EngineProvider {
        override fun engines(settings: AppSettings) = list
        override fun rewriter(settings: AppSettings) = rewriter
    }

    private fun sug(id: String, text: String, original: String, rep: String, cat: IssueCategory, src: EngineSource): Suggestion {
        val i = text.indexOf(original)
        return Suggestion(id, cat, i, i + original.length, original, listOf(rep), "t", "e", src)
    }

    @Test
    fun resultsArriveProgressivelyAndSurviveEarlierAccepts() = runTest {
        val text = "Thsi sentense is bad."
        val claudeGate = CompletableDeferred<Unit>()
        val lt = FakeEngine(EngineSource.LANGUAGE_TOOL) {
            EngineResult(EngineSource.LANGUAGE_TOOL, listOf(sug("lt1", it, "Thsi", "This", IssueCategory.SPELLING, EngineSource.LANGUAGE_TOOL)), language = "English")
        }
        val claude = FakeEngine(EngineSource.CLAUDE, claudeGate) {
            EngineResult(
                EngineSource.CLAUDE,
                listOf(
                    sug("ai1", it, "Thsi", "This", IssueCategory.SPELLING, EngineSource.CLAUDE),
                    sug("ai2", it, "sentense", "sentence", IssueCategory.SPELLING, EngineSource.CLAUDE),
                    sug("ai3", it, "is bad", "needs work", IssueCategory.WORDING, EngineSource.CLAUDE),
                ),
                feedback = "Short and clear.",
            )
        }
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CheckController(scope, { AppSettings(claudeApiKey = "k") }, FakeProvider(listOf(lt, claude)))

        controller.check(text)
        assertEquals(setOf(EngineSource.LANGUAGE_TOOL, EngineSource.CLAUDE), controller.state.value.running)
        scope.advanceUntilIdle()
        assertEquals(listOf("lt1"), controller.state.value.suggestions.map { it.id })
        assertTrue(controller.state.value.isBusy)

        controller.accept("lt1")
        assertEquals("This sentense is bad.", controller.state.value.text)

        claudeGate.complete(Unit)
        scope.advanceUntilIdle()
        val state = controller.state.value
        assertEquals(listOf("ai2", "ai3"), state.suggestions.map { it.id }, "ai1 overlaps the accepted edit")
        assertEquals("Short and clear.", state.feedback)
        assertTrue(state.isDone)

        controller.acceptAll()
        assertEquals("This sentence needs work.", controller.state.value.text)
        controller.undo()
        assertEquals("This sentense is bad.", controller.state.value.text)
    }

    @Test
    fun dictionaryWordsAreFilteredAndSaved() = runTest {
        val text = "Shalom from Haifa"
        val saved = mutableListOf<String>()
        var settings = AppSettings(dictionary = setOf("haifa"))
        val lt = FakeEngine(EngineSource.LANGUAGE_TOOL) {
            EngineResult(
                EngineSource.LANGUAGE_TOOL,
                listOf(
                    sug("a", it, "Shalom", "Salmon", IssueCategory.SPELLING, EngineSource.LANGUAGE_TOOL),
                    sug("b", it, "Haifa", "Hairs", IssueCategory.SPELLING, EngineSource.LANGUAGE_TOOL),
                ),
            )
        }
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CheckController(scope, { settings }, FakeProvider(listOf(lt))) {
            saved += it
            settings = settings.copy(dictionary = settings.dictionary + it)
        }
        controller.check(text)
        scope.advanceUntilIdle()
        assertEquals(listOf("a"), controller.state.value.suggestions.map { it.id })
        controller.addToDictionary("Shalom")
        assertEquals(listOf("Shalom"), saved)
        assertTrue(controller.state.value.suggestions.isEmpty())
    }

    @Test
    fun engineErrorsBecomeNoticesWithoutStoppingOthers() = runTest {
        val text = "Hello wrld"
        val failing = object : CheckEngine {
            override val source = EngineSource.CLAUDE
            override suspend fun check(text: String, settings: AppSettings): EngineResult =
                throw EngineException("Claude: rate limit reached. Try again in a minute.")
        }
        val lt = FakeEngine(EngineSource.LANGUAGE_TOOL) {
            EngineResult(EngineSource.LANGUAGE_TOOL, listOf(sug("a", it, "wrld", "world", IssueCategory.SPELLING, EngineSource.LANGUAGE_TOOL)))
        }
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CheckController(scope, { AppSettings(claudeApiKey = "k") }, FakeProvider(listOf(failing, lt)))
        controller.check(text)
        scope.advanceUntilIdle()
        val state = controller.state.value
        assertEquals(1, state.suggestions.size)
        assertEquals(1, state.notices.size)
        assertTrue(state.notices[0].isError)
        assertTrue(state.isDone)
    }

    @Test
    fun rewriteCanBeAppliedAndUndone() = runTest {
        val rewriter = object : Rewriter {
            override suspend fun rewrite(text: String, style: RewriteStyle, settings: AppSettings) = "Polished: $text"
        }
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = CheckController(scope, { AppSettings(useLanguageTool = false, claudeApiKey = "k") }, FakeProvider(emptyList(), rewriter))
        controller.check("draft")
        controller.rewrite(RewriteStyle.FORMAL)
        assertTrue(controller.state.value.rewrite is RewriteState.Running)
        scope.advanceUntilIdle()
        assertEquals(RewriteState.Ready(RewriteStyle.FORMAL, "Polished: draft"), controller.state.value.rewrite)
        controller.applyRewrite()
        assertEquals("Polished: draft", controller.state.value.text)
        controller.undo()
        assertEquals("draft", controller.state.value.text)
    }
}
