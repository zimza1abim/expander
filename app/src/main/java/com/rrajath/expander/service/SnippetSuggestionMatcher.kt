package com.rrajath.expander.service

import com.rrajath.expander.data.Snippet

internal data class TypedToken(
    val value: String,
    val start: Int,
    val end: Int
)

internal object SnippetSuggestionMatcher {
    // Cursor offsets remain UTF-16. Only the display threshold counts grapheme clusters.
    fun meetsMinimum(value: String, minimum: Int): Boolean {
        if (value.length < minimum || value.isEmpty()) return false
        if (minimum == 1) return true
        if (value.all { it in '!'..'~' || it in '가'..'힣' }) return true
        val iterator = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT)
        iterator.setText(value)
        repeat(minimum) {
            if (iterator.next() == java.text.BreakIterator.DONE) return false
        }
        return true
    }

    fun numberedGroup(rows: List<Snippet>): String? {
        val first = rows.firstOrNull()?.trigger ?: return null
        val prefix = first.trimEnd { it in '0'..'9' }
        if (prefix.isEmpty() || prefix == first) return null
        return prefix.takeIf {
            rows.all { row ->
                row.trigger.length > prefix.length &&
                    row.trigger.startsWith(prefix, ignoreCase = true) &&
                    row.trigger.length - prefix.length <= 4 &&
                    row.trigger.substring(prefix.length).all { ch -> ch in '0'..'9' }
            }
        }
    }

    fun ranked(snippets: List<Snippet>): List<Snippet> = snippets.sortedWith(
        compareBy<Snippet> { it.trigger.length }.thenBy { it.trigger.lowercase(java.util.Locale.ROOT) }
    )
    fun tokenAtCursor(text: String, cursor: Int): TypedToken? {
        if (cursor !in 0..text.length || cursor == 0) return null

        var start = cursor
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        if (start == cursor) return null

        return TypedToken(text.substring(start, cursor), start, cursor)
    }

    fun find(
        snippets: List<Snippet>,
        token: String,
        minimumLength: Int,
        maximumResults: Int
    ): List<Snippet> {
        if (!meetsMinimum(token, minimumLength) || maximumResults <= 0) return emptyList()

        return findRanked(ranked(snippets), token, minimumLength, maximumResults)
    }

    /** Service ranks only when the database changes, not on every keystroke. */
    fun findRanked(snippets: List<Snippet>, token: String, minimumLength: Int, maximumResults: Int): List<Snippet> {
        if (!meetsMinimum(token, minimumLength) || maximumResults <= 0) return emptyList()
        return snippets.asSequence()
            .filter { it.trigger.startsWith(token, ignoreCase = true) }
            .take(maximumResults)
            .toList()
    }
}
