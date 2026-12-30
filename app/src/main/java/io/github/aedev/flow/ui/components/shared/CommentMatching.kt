package io.github.aedev.flow.ui.components.shared

import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.utils.foldForSearch

private val QueryTerm = Regex("""\"([^"]*)"|(\S+)""")
private val Spaces = Regex("""\s+""")

/** The words of a comment search, folded; a "quoted phrase" is one word. */
internal fun commentSearchTerms(query: String): List<String> =
    QueryTerm
        .findAll(query)
        .map { match ->
            match.groupValues
                .drop(1)
                .first { it.isNotEmpty() || match.value.startsWith('"') }
                .trim()
                .replace(Spaces, " ")
                .foldForSearch()
        }.filter(String::isNotEmpty)
        .distinct()
        .toList()

/** Matches comments against search words, folding each text once however often the words change. */
internal class CommentMatcher {
    private val folded = HashMap<String, String>()

    /** Whether every word is in the comment's text or its author's name. */
    fun matches(
        comment: Comment,
        terms: List<String>,
    ): Boolean {
        val text = fold(comment.text)
        val author = fold(comment.author)
        return terms.all { it in text || it in author }
    }

    /** Whether the comment or one of its loaded replies matches. */
    fun matchesThread(
        comment: Comment,
        terms: List<String>,
    ): Boolean = matches(comment, terms) || comment.replies.any { matches(it, terms) }

    private fun fold(text: String): String = folded.getOrPut(text) { text.foldForSearch() }
}

/** Where [terms] are in [text], in order, with overlapping finds joined. */
internal fun foundRanges(
    text: String,
    terms: List<String>,
): List<IntRange> {
    if (text.isEmpty() || terms.isEmpty()) return emptyList()
    val folded = StringBuilder(text.length)
    // For each folded character, where the character it came from starts and ends in the text.
    val starts = ArrayList<Int>(text.length)
    val ends = ArrayList<Int>(text.length)
    var at = 0
    while (at < text.length) {
        val next = at + Character.charCount(text.codePointAt(at))
        val piece = text.substring(at, next).foldForSearch()
        folded.append(piece)
        repeat(piece.length) {
            starts += at
            ends += next
        }
        at = next
    }
    val found =
        terms.flatMap { term ->
            generateSequence(folded.indexOf(term).takeIf { it >= 0 }) { from ->
                folded.indexOf(term, from + term.length).takeIf { it >= 0 }
            }.map { starts[it] until ends[it + term.length - 1] }.toList()
        }
    return found.sortedBy { it.first }.fold(emptyList()) { joined, range ->
        val previous = joined.lastOrNull()
        if (previous != null && range.first <= previous.last + 1) {
            joined.dropLast(1) + listOf(previous.first..maxOf(previous.last, range.last))
        } else {
            joined + listOf(range)
        }
    }
}
