package io.github.alsarantsev.writewell.core

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClaudeEngineTest {
    private lateinit var server: MockWebServer
    private val mapper = jacksonObjectMapper()

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun tearDown() = server.shutdown()

    private fun engine() = ClaudeEngine("test-key", baseUrl = server.url("/").toString().trimEnd('/'))

    private fun messageWithText(json: String, stopReason: String = "end_turn", model: String = "claude-opus-5-5") =
        mapper.writeValueAsString(
            mapOf(
                "id" to "msg_test",
                "type" to "message",
                "role" to "assistant",
                "model" to model,
                "content" to listOf(
                    mapOf("type" to "thinking", "thinking" to "", "signature" to "sig"),
                    mapOf("type" to "text", "text" to json),
                ),
                "stop_reason" to stopReason,
                "stop_sequence" to null,
                "usage" to mapOf("input_tokens" to 120, "output_tokens" to 80),
            ),
        )

    @Test
    fun sendsStructuredRequestAndParsesIssues() = runBlocking {
        val text = "Me and him goes to the shop yesterday. It was closed. Therefore we bought bread."
        val output = mapOf(
            "language" to "English (US)",
            "overallFeedback" to "Clear overall; the last sentence contradicts the previous one.",
            "issues" to listOf(
                mapOf("category" to "GRAMMAR", "original" to "Me and him goes", "replacement" to "He and I went",
                      "title" to "Pronouns and tense", "explanation" to "Use subject pronouns and past tense."),
                mapOf("category" to "COHERENCE", "original" to "Therefore we bought bread.",
                      "replacement" to "So we bought bread somewhere else.",
                      "title" to "Illogical connector", "explanation" to "Buying bread doesn't follow from the shop being closed."),
                mapOf("category" to "WORDING", "original" to "It was closed.", "replacement" to "It was closed.",
                      "title" to "Consider detail", "explanation" to "Say why it was closed."),
                mapOf("category" to "SPELLING", "original" to "not in the text", "replacement" to "x",
                      "title" to "Ghost", "explanation" to "Should be dropped."),
            ),
        )
        server.enqueue(MockResponse().setBody(messageWithText(mapper.writeValueAsString(output))).setHeader("Content-Type", "application/json"))

        val result = engine().check(text, AppSettings(claudeApiKey = "test-key"))

        assertEquals("English (US)", result.language)
        assertEquals("Clear overall; the last sentence contradicts the previous one.", result.feedback)
        assertEquals(3, result.suggestions.size, "the unlocatable issue is dropped")
        val grammar = result.suggestions[0]
        assertEquals(0, grammar.start)
        assertEquals(listOf("He and I went"), grammar.replacements)
        assertEquals(IssueCategory.COHERENCE, result.suggestions[1].category)
        val advisory = result.suggestions[2]
        assertFalse(advisory.hasFix, "replacement equal to original means advice only")

        val request = server.takeRequest()
        assertEquals("/v1/messages", request.path?.substringBefore("?"))
        val credentials = listOfNotNull(request.getHeader("x-api-key"), request.getHeader("Authorization"))
        assertTrue(credentials.any { it.endsWith("test-key") }, "API key is sent")
        assertTrue(request.getHeader("anthropic-beta").orEmpty().contains("server-side-fallback-2026-07-01"))
        val body = mapper.readTree(request.body.readUtf8())
        assertEquals("claude-opus-5-5", body["model"].asText())
        assertEquals("default", body["fallbacks"].asText())
        assertEquals("low", body["output_config"]["effort"].asText())
        val schema = body["output_config"]["format"]["schema"]
        assertEquals("json_schema", body["output_config"]["format"]["type"].asText())
        val issueSchema = schema["properties"]["issues"]["items"]
        assertEquals(
            setOf("SPELLING", "GRAMMAR", "WORDING", "COHERENCE"),
            issueSchema["properties"]["category"]["enum"].map { it.asText() }.toSet(),
        )
        assertTrue(body["system"].toString().contains("proofreading engine"))
        assertTrue(body["messages"][0]["content"].toString().contains("<text>"))
        assertTrue(body["thinking"] == null, "Opus 5.5 always thinks; no thinking parameter is sent")
    }

    @Test
    fun haikuGetsNoServerFallbackAndThoroughMapsToHighEffort() = runBlocking {
        server.enqueue(MockResponse().setBody(messageWithText("""{"rewritten":"Hello, world."}""", model = "claude-haiku-5-5")).setHeader("Content-Type", "application/json"))
        val settings = AppSettings(claudeApiKey = "k", claudeModel = ClaudeModels.HAIKU, thoroughness = Thoroughness.THOROUGH)
        val rewritten = engine().rewrite("hello world", RewriteStyle.IMPROVE, settings)
        assertEquals("Hello, world.", rewritten)
        val body = mapper.readTree(server.takeRequest().body.readUtf8())
        assertEquals("claude-haiku-5-5", body["model"].asText())
        assertTrue(body["fallbacks"] == null)
        assertEquals("high", body["output_config"]["effort"].asText())
        assertTrue(body["messages"][0]["content"].toString().contains(RewriteStyle.IMPROVE.instruction))
    }

    @Test
    fun refusalIsReportedClearly() {
        server.enqueue(MockResponse().setBody(messageWithText("", stopReason = "refusal")).setHeader("Content-Type", "application/json"))
        val e = assertFailsWith<EngineException> {
            runBlocking { engine().check("text", AppSettings(claudeApiKey = "k")) }
        }
        assertTrue(e.message!!.contains("declined"))
    }

    @Test
    fun invalidKeyIsAConfigurationProblem() {
        server.enqueue(
            MockResponse().setResponseCode(401).setHeader("Content-Type", "application/json")
                .setBody("""{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""),
        )
        val e = assertFailsWith<EngineException> {
            runBlocking { engine().check("text", AppSettings(claudeApiKey = "k")) }
        }
        assertTrue(e.isConfigurationProblem)
        assertTrue(e.message!!.contains("API key"))
    }
}
