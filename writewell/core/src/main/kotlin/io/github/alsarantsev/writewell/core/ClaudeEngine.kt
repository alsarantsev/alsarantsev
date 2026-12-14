package io.github.alsarantsev.writewell.core

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.BadRequestException
import com.anthropic.errors.InternalServerException
import com.anthropic.errors.NoCredentialsException
import com.anthropic.errors.NotFoundException
import com.anthropic.errors.OverloadedException
import com.anthropic.errors.PaymentRequiredException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.ServiceUnavailableException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.AnthropicBeta
import com.anthropic.models.beta.messages.BetaOutputConfig
import com.anthropic.models.beta.messages.BetaStopReason
import com.anthropic.models.beta.messages.MessageCreateParams
import com.anthropic.models.beta.messages.StructuredMessage
import com.anthropic.models.beta.messages.StructuredMessageCreateParams
import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import kotlinx.coroutines.future.await
import java.time.Duration
import java.util.concurrent.CompletionException

/**
 * AI checks (all four categories) and rewrites with Claude through the official Anthropic SDK.
 *
 * @param apiKey the user's key. When blank and [allowEnvironmentCredentials] is true, the SDK
 *   looks for credentials itself (ANTHROPIC_API_KEY, or a profile saved by `ant auth login`).
 * @param baseUrl override for tests.
 */
class ClaudeEngine(
    apiKey: String,
    allowEnvironmentCredentials: Boolean = false,
    baseUrl: String? = null,
) : CheckEngine, Rewriter {

    override val source = EngineSource.CLAUDE

    private val client: AnthropicClient = AnthropicOkHttpClient.builder()
        .apply {
            if (apiKey.isNotBlank() || !allowEnvironmentCredentials) apiKey(apiKey.trim()) else fromEnv()
            if (baseUrl != null) baseUrl(baseUrl)
        }
        .timeout(Duration.ofSeconds(120))
        .build()

    override suspend fun check(text: String, settings: AppSettings): EngineResult {
        val params = baseParams(settings)
            .system(ClaudePrompts.PROOFREAD_SYSTEM)
            .addUserMessage(ClaudePrompts.proofreadUserMessage(text, settings))
            .outputConfig(ProofreadOutput::class.java, effortFor(settings))
            .build()
        val output = send(params, settings.claudeModel)
        return EngineResult(
            source = source,
            suggestions = toSuggestions(text, output, settings),
            language = output.language.ifBlank { null },
            feedback = output.overallFeedback.trim().ifBlank { null },
        )
    }

    override suspend fun rewrite(text: String, style: RewriteStyle, settings: AppSettings): String {
        val params = baseParams(settings)
            .system(ClaudePrompts.REWRITE_SYSTEM)
            .addUserMessage(ClaudePrompts.rewriteUserMessage(text, style))
            .outputConfig(RewriteOutput::class.java, effortFor(settings))
            .build()
        return send(params, settings.claudeModel).rewritten.trimEnd()
    }

    private fun baseParams(settings: AppSettings): MessageCreateParams.Builder {
        val model = settings.claudeModel.ifBlank { ClaudeModels.DEFAULT }
        return MessageCreateParams.builder()
            .model(model)
            .maxTokens(MAX_TOKENS)
            .apply {
                // If a safety classifier declines the request, let the API retry it on the
                // model Anthropic recommends instead of failing outright.
                if (ClaudeModels.supportsServerFallback(model)) {
                    addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                    fallbacksDefault()
                }
            }
    }

    private suspend fun <T : Any> send(params: StructuredMessageCreateParams<T>, model: String): T {
        val message: StructuredMessage<T> = try {
            client.async().beta().messages().create(params).await()
        } catch (e: Throwable) {
            throw toEngineException(unwrap(e), model.ifBlank { ClaudeModels.DEFAULT })
        }
        when (message.stopReason().orElse(null)) {
            BetaStopReason.REFUSAL -> {
                val why = message.stopDetails().flatMap { it.explanation() }.orElse(null)
                throw EngineException("Claude declined to process this text." + (why?.let { " ($it)" } ?: ""))
            }
            BetaStopReason.MAX_TOKENS ->
                throw EngineException("Claude: the answer was cut off because the text is very long. Try checking a shorter part.")
            else -> Unit
        }
        return message.content().mapNotNull { block -> block.text().orElse(null)?.text() }.lastOrNull()
            ?: throw EngineException("Claude returned an empty answer. Please try again.")
    }

    private fun unwrap(e: Throwable): Throwable =
        if (e is CompletionException && e.cause != null) e.cause!! else e

    private fun toEngineException(e: Throwable, model: String): Throwable {
        if (e is kotlin.coroutines.cancellation.CancellationException) return e
        val message = when (e) {
            is NoCredentialsException -> return EngineException("Add your Claude API key in Settings to turn on AI checks.", e, isConfigurationProblem = true)
            is UnauthorizedException -> return EngineException("Claude: the API key was rejected. Check it in Settings.", e, isConfigurationProblem = true)
            is PermissionDeniedException -> "Claude: this API key is not allowed to use $model."
            is NotFoundException -> "Claude: model \"$model\" was not found. Pick another model in Settings."
            is PaymentRequiredException -> "Claude: billing problem. Check your plan and credit balance in the Claude Console."
            is RateLimitException -> "Claude: rate limit reached. Try again in a minute."
            is OverloadedException, is ServiceUnavailableException, is InternalServerException ->
                "Claude is temporarily unavailable. Try again shortly."
            is BadRequestException -> "Claude: " + (e.apiMessage().orElse(null) ?: "the request was rejected.")
            is AnthropicServiceException -> "Claude: " + (e.apiMessage().orElse(null) ?: "error ${e.statusCode()}.")
            is AnthropicIoException -> "Claude: network problem (${e.message ?: "no connection"})."
            else -> "Claude: ${e.message ?: e.javaClass.simpleName}"
        }
        return EngineException(message, e)
    }

    private fun effortFor(settings: AppSettings): BetaOutputConfig.Effort = when (settings.thoroughness) {
        Thoroughness.FAST -> BetaOutputConfig.Effort.LOW
        Thoroughness.BALANCED -> BetaOutputConfig.Effort.MEDIUM
        Thoroughness.THOROUGH -> BetaOutputConfig.Effort.HIGH
    }

    companion object {
        private const val MAX_TOKENS = 16_000L

        /** Turns Claude's quoted snippets into positioned suggestions. Unlocatable issues are dropped. */
        internal fun toSuggestions(text: String, output: ProofreadOutput, settings: AppSettings): List<Suggestion> {
            val issues = output.issues.filter { it.original.isNotEmpty() && it.category in settings.enabledCategories }
            val ranges = TextLocator.locateInOrder(text, issues.map { it.original })
            return issues.zip(ranges).mapIndexedNotNull { i, (issue, range) ->
                if (range == null) return@mapIndexedNotNull null
                val actual = text.substring(range.first, range.last + 1)
                val replacement = issue.replacement
                val isAdvisory = replacement == issue.original || replacement == actual
                Suggestion(
                    id = "ai-$i-${range.first}",
                    category = issue.category,
                    start = range.first,
                    end = range.last + 1,
                    original = actual,
                    replacements = if (isAdvisory) emptyList() else listOf(replacement),
                    title = issue.title.ifBlank { issue.category.label },
                    explanation = issue.explanation,
                    source = EngineSource.CLAUDE,
                )
            }
        }
    }
}

@JsonClassDescription("Proofreading report for the user's text")
data class ProofreadOutput(
    @field:JsonPropertyDescription("Language and regional variety of the text, for example \"English (US)\"")
    val language: String = "",
    @field:JsonPropertyDescription("Issues found, in the order they appear in the text. Empty when the text is fine.")
    val issues: List<ProofreadIssue> = emptyList(),
    @field:JsonPropertyDescription("At most two sentences of overall feedback on clarity, tone and flow, or an empty string")
    val overallFeedback: String = "",
)

data class ProofreadIssue(
    @field:JsonPropertyDescription("SPELLING, GRAMMAR, WORDING or COHERENCE")
    val category: IssueCategory = IssueCategory.GRAMMAR,
    @field:JsonPropertyDescription("Exact characters copied from the text, unique within it")
    val original: String = "",
    @field:JsonPropertyDescription("Text that replaces original; equal to original when there is no concrete fix")
    val replacement: String = "",
    @field:JsonPropertyDescription("Two to five words naming the problem")
    val title: String = "",
    @field:JsonPropertyDescription("One short sentence explaining why the change helps")
    val explanation: String = "",
)

data class RewriteOutput(
    @field:JsonPropertyDescription("The rewritten text only")
    val rewritten: String = "",
)
