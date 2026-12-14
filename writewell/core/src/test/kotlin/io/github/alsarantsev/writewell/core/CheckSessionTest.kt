package io.github.alsarantsev.writewell.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CheckSessionTest {
    private fun sug(
        id: String, text: String, original: String, replacement: String?,
        category: IssueCategory = IssueCategory.GRAMMAR, from: Int = 0,
    ): Suggestion {
        val start = text.indexOf(original, from)
        require(start >= 0) { "'$original' not in text" }
        return Suggestion(
            id, category, start, start + original.length, original,
            listOfNotNull(replacement), "t", "e", EngineSource.LANGUAGE_TOOL,
        )
    }

    @Test
    fun acceptShiftsLaterSuggestions() {
        val text = "Thsi is an exmaple."
        val s = CheckSession(text)
        s.addFromOriginal(listOf(sug("a", text, "Thsi", "This"), sug("b", text, "exmaple", "example")))
        assertTrue(s.accept("a"))
        assertEquals("This is an exmaple.", s.text)
        val b = s.suggestions.single()
        assertEquals("exmaple", s.text.substring(b.start, b.end))
        assertTrue(s.accept("b"))
        assertEquals("This is an example.", s.text)
    }

    @Test
    fun replacementOfDifferentLengthMovesOffsets() {
        val text = "I has went to the the store."
        val s = CheckSession(text)
        s.addFromOriginal(listOf(sug("a", text, "has went", "went"), sug("b", text, "the the", "the")))
        s.accept("a")
        assertEquals("I went to the the store.", s.text)
        s.accept("b")
        assertEquals("I went to the store.", s.text)
    }

    @Test
    fun overlappingSuggestionIsDroppedAfterEdit() {
        val text = "He go to school yesterday."
        val s = CheckSession(text)
        s.addFromOriginal(
            listOf(
                sug("a", text, "go", "went"),
                sug("b", text, "He go to school", "He went to school", IssueCategory.WORDING),
            ),
        )
        assertEquals(2, s.suggestions.size)
        s.accept("a")
        assertTrue(s.suggestions.isEmpty())
    }

    @Test
    fun lateResultsAreMappedThroughEarlierEdits() {
        val text = "Ths is good. Its a test."
        val s = CheckSession(text)
        s.addFromOriginal(listOf(sug("a", text, "Ths", "This")))
        s.accept("a")
        // A second engine reports on the ORIGINAL text after the user already accepted "a".
        val late = sug("b", text, "Its", "It's")
        assertEquals(1, s.addFromOriginal(listOf(late)))
        s.accept("b")
        assertEquals("This is good. It's a test.", s.text)
        // A late result inside the edited span is ignored.
        assertEquals(0, s.addFromOriginal(listOf(sug("c", text, "Ths is", "This is"))))
    }

    @Test
    fun duplicatesFromTwoEnginesAreMerged() {
        val text = "Recieve it."
        val s = CheckSession(text)
        s.addFromOriginal(listOf(sug("lt", text, "Recieve", "Receive", IssueCategory.SPELLING)))
        val added = s.addFromOriginal(listOf(sug("ai", text, "Recieve it", "Receive it", IssueCategory.SPELLING)))
        assertEquals(0, added)
        assertEquals(1, s.suggestions.size)
    }

    @Test
    fun acceptAllAppliesNonOverlappingFixesAndKeepsAdvice() {
        val text = "Teh cat sat on teh mat. It was nice."
        val s = CheckSession(text)
        s.addFromOriginal(
            listOf(
                sug("a", text, "Teh", "The", IssueCategory.SPELLING),
                sug("b", text, "teh", "the", IssueCategory.SPELLING, from = 4),
                sug("c", text, "It was nice.", null, IssueCategory.COHERENCE),
            ),
        )
        assertEquals(2, s.acceptAll())
        assertEquals("The cat sat on the mat. It was nice.", s.text)
        assertEquals(listOf("c"), s.suggestions.map { it.id })
    }

    @Test
    fun undoRestoresTextAndSuggestions() {
        val text = "Thsi works."
        val s = CheckSession(text)
        s.addFromOriginal(listOf(sug("a", text, "Thsi", "This")))
        s.accept("a")
        assertTrue(s.undo())
        assertEquals(text, s.text)
        assertEquals(listOf("a"), s.suggestions.map { it.id })
        assertFalse(s.undo())
    }

    @Test
    fun staleSuggestionsAreRejected() {
        val s = CheckSession("Hello")
        val bad = Suggestion("x", IssueCategory.GRAMMAR, 0, 5, "Hallo", listOf("Hi"), "t", "e", EngineSource.CLAUDE)
        assertEquals(0, s.addFromOriginal(listOf(bad)))
        val outOfRange = bad.copy(original = "Hello", end = 9)
        assertEquals(0, s.addFromOriginal(listOf(outOfRange)))
    }

    @Test
    fun replaceAllClearsSuggestionsAndCanBeUndone() {
        val text = "Old text"
        val s = CheckSession(text)
        s.addFromOriginal(listOf(sug("a", text, "Old", "New")))
        s.replaceAll("Completely new text")
        assertEquals("Completely new text", s.text)
        assertTrue(s.suggestions.isEmpty())
        assertEquals(0, s.addFromOriginal(listOf(sug("late", text, "text", "words"))))
        s.undo()
        assertEquals(text, s.text)
    }
}
