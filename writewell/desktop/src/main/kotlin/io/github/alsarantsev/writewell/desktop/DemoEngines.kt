package io.github.alsarantsev.writewell.desktop

import io.github.alsarantsev.writewell.core.AppSettings
import io.github.alsarantsev.writewell.core.CheckEngine
import io.github.alsarantsev.writewell.core.EngineProvider
import io.github.alsarantsev.writewell.core.EngineResult
import io.github.alsarantsev.writewell.core.EngineSource
import io.github.alsarantsev.writewell.core.IssueCategory
import io.github.alsarantsev.writewell.core.RewriteStyle
import io.github.alsarantsev.writewell.core.Rewriter
import io.github.alsarantsev.writewell.core.Suggestion
import kotlinx.coroutines.delay

/**
 * Offline sample results for `--demo`: shows the interface without network access or an API key.
 */
object DemoEngines : EngineProvider {
    const val SAMPLE = "Me and him goes to the libary yesterday. It was closed. Therefore we bought the book online, wich was more cheaper."

    private fun s(id: String, text: String, cat: IssueCategory, original: String, rep: List<String>, title: String, why: String, src: EngineSource): Suggestion? {
        val i = text.indexOf(original)
        if (i < 0) return null
        return Suggestion(id, cat, i, i + original.length, original, rep, title, why, src)
    }

    private val languageTool = object : CheckEngine {
        override val source = EngineSource.LANGUAGE_TOOL
        override suspend fun check(text: String, settings: AppSettings): EngineResult {
            delay(400)
            return EngineResult(
                source,
                listOfNotNull(
                    s("d1", text, IssueCategory.SPELLING, "libary", listOf("library"), "Spelling mistake", "Possible spelling mistake found.", source),
                    s("d2", text, IssueCategory.SPELLING, "wich", listOf("which", "witch"), "Spelling mistake", "Possible spelling mistake found.", source),
                    s("d3", text, IssueCategory.GRAMMAR, "more cheaper", listOf("cheaper"), "Double comparative", "Use either 'more' or '-er', not both.", source),
                ),
                language = "English (US)",
            )
        }
    }

    private val claude = object : CheckEngine, Rewriter {
        override val source = EngineSource.CLAUDE
        override suspend fun check(text: String, settings: AppSettings): EngineResult {
            delay(1500)
            return EngineResult(
                source,
                listOfNotNull(
                    s("c1", text, IssueCategory.GRAMMAR, "Me and him goes", listOf("He and I went"), "Pronouns and tense", "Use subject pronouns, and past tense to match \"yesterday\".", source),
                    s("c2", text, IssueCategory.COHERENCE, "Therefore we", listOf("So instead, we"), "Unclear connection", "\"Therefore\" suggests a logical result; \"so instead\" shows you changed plans.", source),
                    s("c3", text, IssueCategory.WORDING, "It was closed.", listOf("It was closed, unfortunately."), "Add context", "A short comment makes the turn of events clearer.", source),
                ),
                language = "English (US)",
                feedback = "Clear and short. Fix the pronouns and tense in the first sentence; the rest flows well.",
            )
        }

        override suspend fun rewrite(text: String, style: RewriteStyle, settings: AppSettings): String {
            delay(1200)
            return "He and I went to the library yesterday, but it was closed, so we bought the book online, where it was cheaper."
        }
    }

    override fun engines(settings: AppSettings): List<CheckEngine> = listOf(languageTool, claude)
    override fun rewriter(settings: AppSettings): Rewriter = claude
}
