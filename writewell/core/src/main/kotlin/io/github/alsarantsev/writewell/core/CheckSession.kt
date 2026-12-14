package io.github.alsarantsev.writewell.core

/**
 * The text being checked plus the live list of suggestions.
 *
 * Engines report offsets relative to the text they were given ([originalText]). Results can
 * arrive after the user has already accepted other suggestions, so every applied change is
 * recorded in an edit log and late results are mapped through it. A suggestion whose span was
 * touched by an edit is dropped because it no longer describes the text.
 *
 * Not thread-safe: call it from one thread (the UI thread).
 */
class CheckSession(val originalText: String) {

    private data class Edit(val start: Int, val oldLength: Int, val newLength: Int)

    private data class Snapshot(val text: String, val active: List<Suggestion>, val editCount: Int)

    var text: String = originalText
        private set

    private val edits = mutableListOf<Edit>()
    private val active = mutableListOf<Suggestion>()
    private val history = ArrayDeque<Snapshot>()

    /** Active suggestions sorted by position. */
    val suggestions: List<Suggestion>
        get() = active.sortedWith(compareBy<Suggestion>({ it.start }, { it.end }, { it.category.ordinal }))

    val canUndo: Boolean get() = history.isNotEmpty()

    val isModified: Boolean get() = text != originalText

    /**
     * Adds suggestions whose offsets refer to [originalText]. Returns how many were added
     * (duplicates, stale ones and ones overlapping an applied edit are skipped).
     */
    fun addFromOriginal(items: List<Suggestion>): Int {
        var added = 0
        for (item in items) {
            if (item.start < 0 || item.end > originalText.length || item.start >= item.end) continue
            val mapped = mapThroughEdits(item) ?: continue
            if (mapped.end > text.length || text.substring(mapped.start, mapped.end) != mapped.original) continue
            if (active.any { isDuplicate(it, mapped) }) continue
            active += mapped
            added++
        }
        return added
    }

    /** Applies [replacement] (default: the first suggested one). Returns false if nothing changed. */
    fun accept(id: String, replacement: String? = null): Boolean {
        val s = active.firstOrNull { it.id == id } ?: return false
        val rep = replacement ?: s.replacements.firstOrNull() ?: return false
        pushHistory()
        active.remove(s)
        applyEdit(s.start, s.end, rep)
        return true
    }

    /** Applies the first replacement of every fixable suggestion in [categories], left to right. */
    fun acceptAll(categories: Set<IssueCategory> = IssueCategory.entries.toSet()): Int {
        if (active.none { it.hasFix && it.category in categories }) return 0
        pushHistory()
        var applied = 0
        var cursor = 0
        while (true) {
            val next = active
                .filter { it.hasFix && it.category in categories && it.start >= cursor }
                .minWithOrNull(compareBy<Suggestion>({ it.start }, { it.category.ordinal }))
                ?: break
            val rep = next.replacements.first()
            active.remove(next)
            applyEdit(next.start, next.end, rep)
            cursor = next.start + rep.length
            applied++
        }
        return applied
    }

    fun dismiss(id: String): Boolean {
        val s = active.firstOrNull { it.id == id } ?: return false
        pushHistory()
        active.remove(s)
        return true
    }

    /** Removes every spelling suggestion for [word] (used by "Add to dictionary"). */
    fun dismissWord(word: String): Int {
        val matches = active.filter { it.category == IssueCategory.SPELLING && it.original.equals(word, ignoreCase = true) }
        if (matches.isEmpty()) return 0
        pushHistory()
        active.removeAll(matches)
        return matches.size
    }

    /** Replaces the whole text (e.g. with an AI rewrite). All current suggestions become stale. */
    fun replaceAll(newText: String) {
        if (newText == text) return
        pushHistory()
        active.clear()
        applyEdit(0, text.length, newText)
    }

    fun undo(): Boolean {
        val snap = history.removeLastOrNull() ?: return false
        text = snap.text
        active.clear()
        active += snap.active
        while (edits.size > snap.editCount) edits.removeAt(edits.lastIndex)
        return true
    }

    private fun pushHistory() {
        history.addLast(Snapshot(text, active.toList(), edits.size))
        if (history.size > MAX_HISTORY) history.removeFirst()
    }

    private fun applyEdit(start: Int, end: Int, replacement: String) {
        text = text.substring(0, start) + replacement + text.substring(end)
        edits += Edit(start, end - start, replacement.length)
        val delta = replacement.length - (end - start)
        val remapped = active.mapNotNull { s ->
            when {
                s.end <= start -> s
                s.start >= end -> s.shiftedBy(delta)
                else -> null
            }
        }
        active.clear()
        active += remapped
    }

    private fun mapThroughEdits(s: Suggestion): Suggestion? {
        var cur = s
        for (e in edits) {
            cur = when {
                cur.end <= e.start -> cur
                cur.start >= e.start + e.oldLength -> cur.shiftedBy(e.newLength - e.oldLength)
                else -> return null
            }
        }
        return cur
    }

    private fun isDuplicate(a: Suggestion, b: Suggestion): Boolean {
        if (!a.overlaps(b)) return false
        if (a.category == b.category) return true
        return a.start == b.start && a.end == b.end && a.replacements.firstOrNull() == b.replacements.firstOrNull()
    }

    private companion object {
        const val MAX_HISTORY = 100
    }
}
