package io.github.alsarantsev.writewell.core

/** The four kinds of feedback WriteWell gives, in the order they are shown. */
enum class IssueCategory(val label: String) {
    SPELLING("Spelling"),
    GRAMMAR("Grammar"),
    WORDING("Wording"),
    COHERENCE("Coherence"),
}

/** Which checking engine produced a suggestion. */
enum class EngineSource(val label: String) {
    LANGUAGE_TOOL("LanguageTool"),
    CLAUDE("Claude AI"),
}

/**
 * One suggested change. [start]/[end] are character offsets (end exclusive) in the text the
 * suggestion currently refers to. A suggestion without [replacements] is advisory only.
 */
data class Suggestion(
    val id: String,
    val category: IssueCategory,
    val start: Int,
    val end: Int,
    val original: String,
    val replacements: List<String>,
    val title: String,
    val explanation: String,
    val source: EngineSource,
) {
    val hasFix: Boolean get() = replacements.isNotEmpty()

    fun overlaps(other: Suggestion): Boolean = start < other.end && other.start < end

    fun shiftedBy(delta: Int): Suggestion = copy(start = start + delta, end = end + delta)
}

/** What one engine found in the text it was given (offsets refer to that text). */
data class EngineResult(
    val source: EngineSource,
    val suggestions: List<Suggestion>,
    val language: String? = null,
    val feedback: String? = null,
)

/** A checking engine such as LanguageTool or Claude. Implementations must be safe to call off the main thread. */
interface CheckEngine {
    val source: EngineSource
    suspend fun check(text: String, settings: AppSettings): EngineResult
}

/** Rewrites a whole text in a given style (AI only). */
interface Rewriter {
    suspend fun rewrite(text: String, style: RewriteStyle, settings: AppSettings): String
}

enum class RewriteStyle(val label: String, val instruction: String) {
    IMPROVE("Improve", "Improve clarity, grammar and flow. Keep the length and tone roughly the same."),
    FORMAL("More formal", "Make it more formal and professional, suitable for work email or business documents."),
    FRIENDLY("More friendly", "Make it warmer, friendlier and more conversational."),
    CONCISE("Shorter", "Make it shorter and more direct. Remove filler and repetition but keep every important point."),
    SIMPLE("Simpler", "Use simpler words and shorter sentences so a non-native reader understands it easily."),
}

/** A user-facing error raised by an engine, with a message that can be shown as-is. */
class EngineException(message: String, cause: Throwable? = null, val isConfigurationProblem: Boolean = false) :
    Exception(message, cause)
