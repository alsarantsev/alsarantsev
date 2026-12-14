package io.github.alsarantsev.writewell.core

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LanguageToolEngineTest {
    private lateinit var server: MockWebServer

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterTest
    fun tearDown() = server.shutdown()

    private fun settings() = AppSettings(languageToolUrl = server.url("/").toString(), motherTongue = "ru")

    // Shape taken from the LanguageTool /v2/check documentation.
    private val sample = """
        {
          "software": {"name": "LanguageTool", "version": "6.6"},
          "language": {"name": "English (US)", "code": "en-US",
                       "detectedLanguage": {"name": "English (US)", "code": "en-US", "confidence": 0.98}},
          "matches": [
            {"message": "Possible spelling mistake found.", "shortMessage": "Spelling mistake",
             "replacements": [{"value": "This"}, {"value": "Thus"}], "offset": 0, "length": 4,
             "context": {"text": "Thsi are a test", "offset": 0, "length": 4}, "sentence": "Thsi are a test",
             "type": {"typeName": "UnknownWord"},
             "rule": {"id": "MORFOLOGIK_RULE_EN_US", "description": "Possible spelling mistake",
                      "issueType": "misspelling", "category": {"id": "TYPOS", "name": "Possible Typo"}}},
            {"message": "The verb 'are' does not agree with the subject.", "shortMessage": "",
             "replacements": [{"value": "is"}], "offset": 5, "length": 3,
             "rule": {"id": "AGREEMENT", "description": "Subject-verb agreement", "issueType": "grammar",
                      "category": {"id": "GRAMMAR", "name": "Grammar"}}},
            {"message": "Consider a shorter alternative.", "replacements": [{"value": "test"}],
             "offset": 11, "length": 4,
             "rule": {"id": "WORDY", "description": "Wordiness", "issueType": "style",
                      "category": {"id": "REDUNDANCY", "name": "Redundant Phrases"}}}
          ]
        }
    """.trimIndent()

    @Test
    fun parsesMatchesAndMapsCategories() = runBlocking {
        server.enqueue(MockResponse().setBody(sample).setHeader("Content-Type", "application/json"))
        val text = "Thsi are a test"
        val result = LanguageToolEngine().check(text, settings())

        assertEquals("English (US)", result.language)
        assertEquals(3, result.suggestions.size)
        val (spelling, grammar, wording) = result.suggestions
        assertEquals(IssueCategory.SPELLING, spelling.category)
        assertEquals("Thsi", spelling.original)
        assertEquals(listOf("This", "Thus"), spelling.replacements)
        assertEquals("Spelling mistake", spelling.title)
        assertEquals(IssueCategory.GRAMMAR, grammar.category)
        assertEquals("Subject-verb agreement", grammar.title, "falls back to rule description")
        assertEquals(IssueCategory.WORDING, wording.category)

        val request = server.takeRequest()
        assertEquals("/v2/check", request.path)
        val form = request.body.readUtf8().split("&").associate {
            val (k, v) = it.split("=", limit = 2)
            k to URLDecoder.decode(v, "UTF-8")
        }
        assertEquals(text, form["text"])
        assertEquals("auto", form["language"])
        assertEquals("ru", form["motherTongue"])
        assertEquals("picky", form["level"])
    }

    @Test
    fun rateLimitBecomesFriendlyError() {
        server.enqueue(MockResponse().setResponseCode(429).setBody("Too many requests"))
        val e = assertFailsWith<EngineException> {
            runBlocking { LanguageToolEngine().check("Hello", settings()) }
        }
        assertTrue(e.message!!.contains("too many checks"))
    }

    @Test
    fun longTextIsSplitAndOffsetsAreAdjusted() {
        val paragraph = "word ".repeat(1000).trim()
        val text = listOf(paragraph, paragraph, paragraph, paragraph).joinToString("\n\n")
        val chunks = LanguageToolEngine.chunk(text, max = 6_000)
        assertTrue(chunks.size > 1)
        assertEquals(text, chunks.joinToString("") { it.text })
        chunks.forEach { assertTrue(it.text.length <= 6_000) }
        assertEquals(chunks.drop(1).map { it.offset }, chunks.dropLast(1).map { it.offset + it.text.length })
    }

    @Test
    fun categorizesUnknownRulesAsGrammar() {
        assertEquals(IssueCategory.GRAMMAR, LanguageToolEngine.categorize(null))
        assertEquals(IssueCategory.GRAMMAR, LanguageToolEngine.categorize(LtRule(issueType = "typographical", category = LtCategory("PUNCTUATION"))))
        assertEquals(IssueCategory.SPELLING, LanguageToolEngine.categorize(LtRule(issueType = "locale-violation")))
    }
}
