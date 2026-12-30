package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import org.junit.Test

class CommentMatchingTest {
    private val matcher = CommentMatcher()

    private fun comment(
        text: String,
        author: String = "@someone",
        replies: List<Comment> = emptyList(),
    ) = Comment(
        id = text,
        author = author,
        authorThumbnail = "",
        text = text,
        likeCount = 0,
        publishedTime = "",
        replies = replies,
    )

    private fun matches(
        comment: Comment,
        query: String,
    ) = matcher.matches(comment, commentSearchTerms(query))

    private fun found(
        text: String,
        query: String,
    ) = foundRanges(text, commentSearchTerms(query)).map { text.substring(it) }

    @Test
    fun `a query splits into words, keeps a quoted phrase whole and drops repeats`() {
        assertThat(commentSearchTerms("  Sung  \"solo   leveling\" sung ")).containsExactly("sung", "solo leveling").inOrder()
        assertThat(commentSearchTerms("\"\" ")).isEmpty()
        assertThat(commentSearchTerms("   ")).isEmpty()
    }

    @Test
    fun `every word must be in the text or the author's name`() {
        assertThat(matches(comment("The MC is called Jinwoo"), "jinwoo mc")).isTrue()
        assertThat(matches(comment("The MC is called Jinwoo"), "jinwoo manhwa")).isFalse()
        assertThat(matches(comment("chapter 110", "@ReadsManhwa"), "readsmanhwa 110")).isTrue()
    }

    @Test
    fun `case and accents are ignored`() {
        assertThat(matches(comment("Caf\u00e9 R\u00c9SUM\u00c9"), "cafe resume")).isTrue()
    }

    @Test
    fun `a phrase matches only as written`() {
        assertThat(matches(comment("solo leveling season 2"), "\"solo leveling\"")).isTrue()
        assertThat(matches(comment("leveling solo"), "\"solo leveling\"")).isFalse()
    }

    @Test
    fun `a comment is kept for a loaded reply that matches`() {
        val terms = commentSearchTerms("omniscient")
        val asked = comment("what is the name?", replies = listOf(comment("Omniscient Reader")))

        assertThat(matcher.matches(asked, terms)).isFalse()
        assertThat(matcher.matchesThread(asked, terms)).isTrue()
        assertThat(matcher.matchesThread(comment("what is the name?"), terms)).isFalse()
    }

    @Test
    fun `finds are marked in the original text, joined where they overlap`() {
        assertThat(found("Caf\u00e9 and CAFE", "cafe")).containsExactly("Caf\u00e9", "CAFE").inOrder()
        assertThat(found("solo leveling", "\"solo lev\" leveling")).containsExactly("solo leveling")
        assertThat(found("ok \uD83D\uDC4D Caf\u00e9 \uD83D\uDC4D", "caf\u00e9")).containsExactly("Caf\u00e9")
        assertThat(found("anything", "")).isEmpty()
    }
}
