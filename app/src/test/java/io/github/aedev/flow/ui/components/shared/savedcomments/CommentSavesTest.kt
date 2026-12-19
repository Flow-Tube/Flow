package io.github.aedev.flow.ui.components.shared.savedcomments

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentTargetKind
import io.github.aedev.flow.data.model.Comment
import org.junit.Test

class CommentSavesTest {
    private fun saved(id: String) =
        SavedComment(
            id = id,
            text = "stored $id",
            authorName = "author",
            authorChannelId = "",
            authorAvatarUrl = "",
            likeCountText = "",
            publishedText = "",
            publishedAt = null,
            image = null,
            target = SavedCommentTarget("video", SavedCommentTargetKind.Video),
            savedAt = 0L,
        )

    private fun live(
        id: String,
        replies: List<Comment> = emptyList(),
    ) = Comment(
        id = id,
        author = "author",
        authorThumbnail = "",
        text = "live $id",
        likeCount = 0,
        publishedTime = "",
        replies = replies,
    )

    @Test
    fun `rows use the loaded comment or reply and fall back to what was stored`() {
        val rows = savedCommentRows(listOf(saved("a"), saved("a.1"), saved("gone")), listOf(live("a", replies = listOf(live("a.1")))))

        assertThat(rows.map { it.text }).containsExactly("live a", "live a.1", "stored gone").inOrder()
    }

    @Test
    fun `an unsaved row stays in place until the chip is left`() {
        val kept = SavedCommentRows()
        kept.with(listOf(saved("b"), saved("a")))

        assertThat(kept.with(listOf(saved("a"))).map { it.id }).containsExactly("b", "a").inOrder()
        assertThat(SavedCommentRows().with(listOf(saved("a"))).map { it.id }).containsExactly("a")
    }

    @Test
    fun `nothing counts as saved before the saves are read`() {
        assertThat(CommentSaves(saved = null, onToggle = {}).isSaved("a")).isFalse()
        assertThat(CommentSaves(saved = listOf(saved("a")), onToggle = {}).isSaved("a")).isTrue()
    }
}
