package io.github.alsarantsev.writewell.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextLocatorTest {
    @Test
    fun findsExactMatch() {
        assertEquals(4..6, TextLocator.find("The teh cat", "teh"))
    }

    @Test
    fun repeatedSnippetsMapToSuccessiveOccurrences() {
        val text = "teh dog and teh cat"
        val ranges = TextLocator.locateInOrder(text, listOf("teh", "teh"))
        assertEquals(listOf(0..2, 12..14), ranges)
    }

    @Test
    fun outOfOrderIssuesFallBackToSearchFromStart() {
        val text = "alpha beta gamma"
        val ranges = TextLocator.locateInOrder(text, listOf("gamma", "alpha"))
        assertEquals(listOf(11..15, 0..4), ranges)
    }

    @Test
    fun matchesDespiteCurlyQuotesAndCollapsedSpaces() {
        val text = "It’s a  “good” idea."
        val range = TextLocator.find(text, "It's a \"good\"")!!
        assertEquals("It’s a  “good”", text.substring(range.first, range.last + 1))
    }

    @Test
    fun returnsNullWhenMissing() {
        assertNull(TextLocator.find("Hello world", "planet"))
        assertNull(TextLocator.find("Hello world", ""))
    }

    @Test
    fun worksWithCyrillicAndHebrew() {
        assertEquals(8..13, TextLocator.find("Привет, малако!", "малако"))
        val hebrew = "שלום עולם"
        assertEquals(5..8, TextLocator.find(hebrew, "עולם"))
    }
}
