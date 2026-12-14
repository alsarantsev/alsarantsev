package io.github.alsarantsev.writewell.core

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.databind.json.JsonMapper
import com.fasterxml.jackson.module.kotlin.KotlinFeature
import com.fasterxml.jackson.module.kotlin.kotlinModule
import com.fasterxml.jackson.module.kotlin.readValue

/** How hard Claude thinks before answering. Maps to the API's `effort` setting. */
enum class Thoroughness(val label: String, val description: String) {
    FAST("Fast", "Quickest answers, good for everyday messages"),
    BALANCED("Balanced", "A bit slower, catches more subtle issues"),
    THOROUGH("Thorough", "Slowest, best for important documents"),
}

data class ModelOption(val id: String, val label: String, val note: String)

object ClaudeModels {
    const val OPUS = "claude-opus-5-5"
    const val SONNET = "claude-sonnet-5-5"
    const val HAIKU = "claude-haiku-5-5"
    const val DEFAULT = OPUS

    val options = listOf(
        ModelOption(OPUS, "Claude Opus 5.5", "Best quality"),
        ModelOption(SONNET, "Claude Sonnet 5.5", "Faster, about half the price of Opus"),
        ModelOption(HAIKU, "Claude Haiku 5.5", "Fastest and cheapest"),
    )

    /** Models that accept the server-side refusal fallback (`fallbacks: "default"`). */
    fun supportsServerFallback(model: String): Boolean = model == OPUS || model == SONNET
}

const val DEFAULT_LANGUAGETOOL_URL = "https://api.languagetool.org"

/** Everything the user can configure. Stored as JSON by each platform. */
@JsonIgnoreProperties(ignoreUnknown = true)
data class AppSettings(
    // Free engine: LanguageTool (spelling + grammar + some wording). No key needed.
    val useLanguageTool: Boolean = true,
    val languageToolUrl: String = DEFAULT_LANGUAGETOOL_URL,
    val languageToolPicky: Boolean = true,
    // AI engine: Claude (all four categories + rewrite). Needs an API key.
    val useClaude: Boolean = true,
    val claudeApiKey: String = "",
    val claudeModel: String = ClaudeModels.DEFAULT,
    val thoroughness: Thoroughness = Thoroughness.FAST,
    /** "auto" or a language code such as en-US, en-GB, ru-RU, de-DE, he-IL. */
    val language: String = "auto",
    /** Your native language (e.g. "ru"). Helps LanguageTool catch false friends. */
    val motherTongue: String = "",
    /** Language for explanations; empty = same language as the text. */
    val explanationLanguage: String = "",
    val enabledCategories: Set<IssueCategory> = IssueCategory.entries.toSet(),
    /** Words that should never be flagged as misspellings. */
    val dictionary: Set<String> = emptySet(),
    // Desktop only: press Ctrl+C twice (Cmd+C on macOS) to check the selected text.
    val doubleCopyTrigger: Boolean = true,
) {
    val hasClaudeKey: Boolean get() = claudeApiKey.isNotBlank()

    fun isInDictionary(word: String): Boolean =
        dictionary.any { it.equals(word.trim(), ignoreCase = true) }

    companion object {
        // Lenient on purpose: settings written by a newer or older version must still load.
        private val mapper = JsonMapper.builder()
            .addModule(kotlinModule { enable(KotlinFeature.NullIsSameAsDefault) })
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.READ_UNKNOWN_ENUM_VALUES_AS_NULL)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build()

        fun fromJson(json: String): AppSettings =
            runCatching { mapper.readValue<AppSettings>(json) }
                .map { it.copy(enabledCategories = it.enabledCategories.filterNotNullTo(mutableSetOf())) }
                .getOrElse { AppSettings() }

        fun toJson(settings: AppSettings): String = mapper.writeValueAsString(settings)
    }
}
