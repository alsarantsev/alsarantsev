package io.github.alsarantsev.writewell.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class Notice(val text: String, val isError: Boolean = true)

sealed interface RewriteState {
    data object Idle : RewriteState
    data class Running(val style: RewriteStyle) : RewriteState
    data class Ready(val style: RewriteStyle, val text: String) : RewriteState
    data class Failed(val message: String) : RewriteState
}

/** Everything a UI needs to draw a check. Immutable; a new value is published on every change. */
data class CheckState(
    val text: String = "",
    val suggestions: List<Suggestion> = emptyList(),
    val running: Set<EngineSource> = emptySet(),
    val notices: List<Notice> = emptyList(),
    val language: String? = null,
    val feedback: String? = null,
    val rewrite: RewriteState = RewriteState.Idle,
    val canUndo: Boolean = false,
    val isModified: Boolean = false,
    val canRewrite: Boolean = false,
    val started: Boolean = false,
) {
    val isBusy: Boolean get() = running.isNotEmpty()
    val isDone: Boolean get() = started && running.isEmpty()
    fun count(category: IssueCategory): Int = suggestions.count { it.category == category }
    val fixableCount: Int get() = suggestions.count { it.hasFix }
}

/** Creates engines from the current settings. Swappable for tests and for platform tweaks. */
interface EngineProvider {
    fun engines(settings: AppSettings): List<CheckEngine>
    fun rewriter(settings: AppSettings): Rewriter?
}

/**
 * Default engines: LanguageTool when enabled, Claude when enabled and a key is available.
 * On desktop [allowEnvironmentCredentials] lets Claude use ANTHROPIC_API_KEY or `ant auth login`.
 */
class DefaultEngineProvider(private val allowEnvironmentCredentials: Boolean = false) : EngineProvider {
    private val languageTool = LanguageToolEngine()
    private var claude: Pair<String, ClaudeEngine>? = null

    @Synchronized
    private fun claudeFor(settings: AppSettings): ClaudeEngine? {
        if (!settings.useClaude) return null
        if (!settings.hasClaudeKey && !(allowEnvironmentCredentials && environmentHasCredentials())) return null
        val key = settings.claudeApiKey.trim()
        claude?.let { (k, engine) -> if (k == key) return engine }
        return ClaudeEngine(key, allowEnvironmentCredentials).also { claude = key to it }
    }

    override fun engines(settings: AppSettings): List<CheckEngine> = buildList {
        if (settings.useLanguageTool) add(languageTool)
        claudeFor(settings)?.let(::add)
    }

    override fun rewriter(settings: AppSettings): Rewriter? = claudeFor(settings)

    private fun environmentHasCredentials(): Boolean =
        !System.getenv("ANTHROPIC_API_KEY").isNullOrBlank() ||
            !System.getenv("ANTHROPIC_AUTH_TOKEN").isNullOrBlank() ||
            java.io.File(System.getProperty("user.home"), ".config/anthropic").isDirectory
}

/**
 * Runs a check with all enabled engines in parallel and keeps [state] up to date as results
 * arrive and as the user accepts or dismisses suggestions. Call its methods from the UI thread;
 * [scope] should use the UI dispatcher.
 */
class CheckController(
    private val scope: CoroutineScope,
    private val settings: () -> AppSettings,
    private val engineProvider: EngineProvider,
    /** Called when the user adds a word to the personal dictionary, so the app can save it. */
    private val onAddToDictionary: (String) -> Unit = {},
) {
    private val _state = MutableStateFlow(CheckState())
    val state: StateFlow<CheckState> = _state.asStateFlow()

    private var session = CheckSession("")
    private var checkJob: Job? = null
    private var rewriteJob: Job? = null
    private var language: String? = null
    private var feedback: String? = null
    private var running: Set<EngineSource> = emptySet()
    private var notices: List<Notice> = emptyList()
    private var rewrite: RewriteState = RewriteState.Idle
    private var started = false

    /** Starts checking [text], cancelling any check in progress. */
    fun check(text: String) {
        cancel()
        val current = settings()
        session = CheckSession(text)
        language = null
        feedback = null
        notices = emptyList()
        rewrite = RewriteState.Idle
        started = true
        val engines = current.let(engineProvider::engines)
        running = engines.map { it.source }.toSet()
        if (text.isBlank()) {
            running = emptySet()
        } else if (engines.isEmpty()) {
            notices = listOf(Notice("No checking engine is turned on. Enable LanguageTool or add a Claude API key in Settings."))
        } else if (engines.none { it.source == EngineSource.CLAUDE } && current.useClaude && !current.hasClaudeKey) {
            notices = listOf(Notice("Add a Claude API key in Settings for wording and coherence checks.", isError = false))
        }
        publish()

        if (text.isBlank() || engines.isEmpty()) return
        val checkedSession = session
        checkJob = scope.launch {
            for (engine in engines) {
                launch {
                    try {
                        val result = engine.check(text, current)
                        if (session !== checkedSession) return@launch
                        val wanted = result.suggestions.filter {
                            it.category in current.enabledCategories &&
                                !(it.category == IssueCategory.SPELLING && current.isInDictionary(it.original))
                        }
                        session.addFromOriginal(wanted)
                        if (language == null || engine.source == EngineSource.CLAUDE) language = result.language ?: language
                        if (result.feedback != null) feedback = result.feedback
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (session === checkedSession) notices = notices + noticeFor(e)
                    } finally {
                        if (session === checkedSession) {
                            running = running - engine.source
                            publish()
                        }
                    }
                }
            }
        }
    }

    fun accept(id: String, replacement: String? = null) = mutate { session.accept(id, replacement) }

    fun dismiss(id: String) = mutate { session.dismiss(id) }

    fun acceptAll(categories: Set<IssueCategory> = IssueCategory.entries.toSet()) = mutate { session.acceptAll(categories) > 0 }

    fun undo() = mutate { session.undo() }

    fun addToDictionary(word: String) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        onAddToDictionary(clean)
        mutate { session.dismissWord(clean) > 0 }
    }

    fun rewrite(style: RewriteStyle) {
        val rewriter = engineProvider.rewriter(settings()) ?: run {
            rewrite = RewriteState.Failed("Rewriting needs a Claude API key. Add one in Settings.")
            publish()
            return
        }
        rewriteJob?.cancel()
        val text = session.text
        val current = settings()
        rewrite = RewriteState.Running(style)
        publish()
        rewriteJob = scope.launch {
            rewrite = try {
                RewriteState.Ready(style, rewriter.rewrite(text, style, current))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RewriteState.Failed(noticeFor(e).text)
            }
            publish()
        }
    }

    /** Replaces the text with the finished rewrite. */
    fun applyRewrite() {
        val ready = rewrite as? RewriteState.Ready ?: return
        session.replaceAll(ready.text)
        rewrite = RewriteState.Idle
        feedback = null
        publish()
    }

    fun discardRewrite() {
        rewriteJob?.cancel()
        rewrite = RewriteState.Idle
        publish()
    }

    fun cancel() {
        checkJob?.cancel()
        rewriteJob?.cancel()
        checkJob = null
        rewriteJob = null
        running = emptySet()
    }

    /** Current (possibly corrected) text. */
    val text: String get() = session.text

    private inline fun mutate(block: () -> Boolean) {
        if (block()) publish()
    }

    private fun noticeFor(e: Exception): Notice = when (e) {
        is EngineException -> Notice(e.message ?: "Something went wrong.", isError = !e.isConfigurationProblem)
        else -> Notice("Unexpected error: ${e.message ?: e.javaClass.simpleName}")
    }

    private fun publish() {
        _state.value = CheckState(
            text = session.text,
            suggestions = session.suggestions,
            running = running,
            notices = notices,
            language = language,
            feedback = feedback,
            rewrite = rewrite,
            canUndo = session.canUndo,
            isModified = session.isModified,
            canRewrite = engineProvider.rewriter(settings()) != null,
            started = started,
        )
    }
}
