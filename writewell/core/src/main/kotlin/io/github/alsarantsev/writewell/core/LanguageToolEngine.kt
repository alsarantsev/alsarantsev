package io.github.alsarantsev.writewell.core

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Free spelling and grammar checks through the LanguageTool HTTP API
 * (https://languagetool.org/http-api/). Works with the public server (no key, limited to
 * 20 requests per minute) or with a self-hosted server for privacy and no limits.
 */
class LanguageToolEngine(
    private val http: OkHttpClient = defaultHttpClient,
) : CheckEngine {

    override val source = EngineSource.LANGUAGE_TOOL

    override suspend fun check(text: String, settings: AppSettings): EngineResult = withContext(Dispatchers.IO) {
        val suggestions = mutableListOf<Suggestion>()
        var language: String? = null
        for (chunk in chunk(text)) {
            val response = request(chunk.text, settings)
            if (language == null) language = response.language?.detectedLanguage?.name ?: response.language?.name
            response.matches.forEachIndexed { i, m ->
                toSuggestion(m, chunk, text, i)?.let(suggestions::add)
            }
        }
        EngineResult(source, suggestions, language = language)
    }

    private suspend fun request(text: String, settings: AppSettings): LtResponse {
        val form = FormBody.Builder()
            .add("text", text)
            .add("language", settings.language.ifBlank { "auto" })
            .apply {
                if (settings.motherTongue.isNotBlank()) add("motherTongue", settings.motherTongue.trim())
                if (settings.languageToolPicky) add("level", "picky")
            }
            .build()
        val url = settings.languageToolUrl.trim().trimEnd('/').ifBlank { DEFAULT_LANGUAGETOOL_URL } + "/v2/check"
        val request = Request.Builder().url(url).post(form).header("Accept", "application/json").build()

        val body = try {
            http.newCall(request).await().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> body
                    response.code == 429 -> throw EngineException("LanguageTool: too many checks in a short time. Wait a minute or use your own LanguageTool server.")
                    response.code == 413 -> throw EngineException("LanguageTool: the text is too long for this server.")
                    else -> throw EngineException("LanguageTool: ${body.lineSequence().firstOrNull()?.take(160)?.ifBlank { null } ?: "HTTP ${response.code}"}")
                }
            }
        } catch (e: EngineException) {
            throw e
        } catch (e: IOException) {
            throw EngineException("LanguageTool: can't reach $url (${e.message ?: "network error"}).", e)
        }
        return try {
            mapper.readValue<LtResponse>(body)
        } catch (e: Exception) {
            throw EngineException("LanguageTool: unexpected response from the server.", e)
        }
    }

    private fun toSuggestion(m: LtMatch, chunk: Chunk, fullText: String, index: Int): Suggestion? {
        if (m.length <= 0) return null
        val start = chunk.offset + m.offset
        val end = start + m.length
        if (start < 0 || end > fullText.length) return null
        val rule = m.rule
        val title = m.shortMessage?.takeIf { it.isNotBlank() } ?: rule?.description ?: "Possible issue"
        return Suggestion(
            id = "lt-${chunk.offset}-$index-${rule?.id ?: "rule"}",
            category = categorize(rule),
            start = start,
            end = end,
            original = fullText.substring(start, end),
            replacements = m.replacements.mapNotNull { it.value }.filter { it.isNotEmpty() }.distinct().take(MAX_REPLACEMENTS),
            title = title,
            explanation = m.message.orEmpty(),
            source = source,
        )
    }

    internal data class Chunk(val offset: Int, val text: String)

    companion object {
        /** The public API accepts up to 20 KB per request; stay well below it. */
        internal const val MAX_CHUNK = 15_000
        private const val MAX_REPLACEMENTS = 5

        private val mapper = jacksonObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)

        val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .build()
        }

        private val wordingCategories = setOf(
            "STYLE", "REDUNDANCY", "PLAIN_ENGLISH", "WIKIPEDIA", "COLLOQUIALISMS", "REPETITIONS_STYLE",
            "REPETITIONS", "GENDER_NEUTRALITY", "SEMANTICS", "CREATIVE_WRITING", "TEXT_ANALYSIS",
        )
        private val wordingIssueTypes = setOf("style", "register", "duplication", "inconsistency")

        /** Maps LanguageTool's rule metadata onto WriteWell's four categories. */
        internal fun categorize(rule: LtRule?): IssueCategory {
            val issueType = rule?.issueType?.lowercase()
            val category = rule?.category?.id?.uppercase()
            return when {
                issueType == "misspelling" || category == "TYPOS" || issueType == "locale-violation" -> IssueCategory.SPELLING
                category in wordingCategories || issueType in wordingIssueTypes -> IssueCategory.WORDING
                else -> IssueCategory.GRAMMAR
            }
        }

        /** Splits long texts at paragraph (or line) breaks so each request stays under [MAX_CHUNK]. */
        internal fun chunk(text: String, max: Int = MAX_CHUNK): List<Chunk> {
            if (text.length <= max) return listOf(Chunk(0, text))
            val chunks = mutableListOf<Chunk>()
            var start = 0
            while (start < text.length) {
                var end = minOf(start + max, text.length)
                if (end < text.length) {
                    val window = text.substring(start, end)
                    val cut = listOf("\n\n", "\n", ". ", " ")
                        .map { window.lastIndexOf(it) }
                        .firstOrNull { it > max / 2 }
                    if (cut != null) end = start + cut + 1
                }
                chunks += Chunk(start, text.substring(start, end))
                start = end
            }
            return chunks
        }
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LtResponse(val language: LtLanguage? = null, val matches: List<LtMatch> = emptyList())

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LtLanguage(val name: String? = null, val code: String? = null, val detectedLanguage: LtLanguage? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LtMatch(
    val message: String? = null,
    val shortMessage: String? = null,
    val offset: Int = 0,
    val length: Int = 0,
    val replacements: List<LtReplacement> = emptyList(),
    val rule: LtRule? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LtReplacement(val value: String? = null)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LtRule(
    val id: String? = null,
    val description: String? = null,
    val issueType: String? = null,
    val category: LtCategory? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class LtCategory(val id: String? = null, val name: String? = null)

/** Suspends until the OkHttp call completes; cancelling the coroutine cancels the HTTP call. */
internal suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = cont.resume(response)
        override fun onFailure(call: Call, e: IOException) {
            if (!cont.isCancelled) cont.resumeWithException(e)
        }
    })
}
