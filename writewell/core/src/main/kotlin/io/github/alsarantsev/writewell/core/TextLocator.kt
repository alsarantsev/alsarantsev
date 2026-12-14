package io.github.alsarantsev.writewell.core

/**
 * Finds snippets quoted by the AI inside the original text. Language models sometimes change
 * curly quotes to straight ones or collapse double spaces, so when an exact match fails we
 * retry on a normalized copy of the text and map the hit back to real offsets.
 */
object TextLocator {

    /** Returns the [start, end) range of [needle] at or after [from], or null if not found. */
    fun find(text: String, needle: String, from: Int = 0): IntRange? {
        if (needle.isEmpty()) return null
        val exact = text.indexOf(needle, from.coerceIn(0, text.length))
        if (exact >= 0) return exact until exact + needle.length

        val haystack = Normalized.of(text)
        val normNeedle = Normalized.of(needle).chars.toString().trim()
        if (normNeedle.isEmpty()) return null
        val normFrom = haystack.normalizedIndexFor(from)
        val hit = haystack.chars.indexOf(normNeedle, normFrom)
        if (hit < 0) return null
        val start = haystack.originalIndex[hit]
        val end = haystack.originalIndex[hit + normNeedle.length - 1] + 1
        return start until end
    }

    /**
     * Locates each snippet in document order: every search starts after the previous hit so that
     * a word repeated in the text maps to successive occurrences. Falls back to searching from
     * the beginning when the model listed issues out of order.
     */
    fun locateInOrder(text: String, snippets: List<String>): List<IntRange?> {
        var cursor = 0
        return snippets.map { snippet ->
            val range = find(text, snippet, cursor) ?: find(text, snippet, 0)
            if (range != null && range.first >= cursor) cursor = range.last + 1
            range
        }
    }

    private class Normalized(val chars: StringBuilder, val originalIndex: IntArray) {
        fun normalizedIndexFor(original: Int): Int {
            if (original <= 0) return 0
            val i = originalIndex.indexOfFirst { it >= original }
            return if (i < 0) chars.length else i
        }

        companion object {
            fun of(s: String): Normalized {
                val out = StringBuilder(s.length)
                val map = IntArray(s.length)
                var lastWasSpace = false
                for ((i, c) in s.withIndex()) {
                    val n = normalizeChar(c)
                    if (n == ' ') {
                        if (lastWasSpace) continue
                        lastWasSpace = true
                    } else {
                        lastWasSpace = false
                    }
                    map[out.length] = i
                    out.append(n)
                }
                return Normalized(out, map.copyOf(out.length))
            }

            private fun normalizeChar(c: Char): Char = when (c) {
                '‘', '’', '‚', '‛', '′', '`' -> '\''
                '“', '”', '„', '‟', '″', '«', '»' -> '"'
                '–', '—', '−' -> '-'
                '…' -> '.'
                else -> if (c.isWhitespace() || c == ' ' || c == ' ' || c == ' ') ' ' else c
            }
        }
    }
}
