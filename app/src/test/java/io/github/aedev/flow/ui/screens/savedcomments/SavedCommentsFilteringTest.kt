package io.github.aedev.flow.ui.screens.savedcomments

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.comments.SavedComment
import io.github.aedev.flow.data.comments.SavedCommentTarget
import io.github.aedev.flow.data.comments.SavedCommentTargetKind
import org.junit.Test

class SavedCommentsFilteringTest {
    private fun saved(
        id: String,
        text: String = "",
        title: String = "",
        kind: SavedCommentTargetKind = SavedCommentTargetKind.Video,
    ) = SavedComment(
        id = id,
        text = text,
        authorName = "@author$id",
        authorChannelId = "",
        authorAvatarUrl = "",
        likeCountText = "",
        publishedText = "",
        publishedAt = null,
        image = null,
        target = SavedCommentTarget("video$id", kind, title = title),
        savedAt = 0L,
    )

    @Test
    fun `search needs every word, in the comment, its author or what it is under`() {
        val all = listOf(saved("1", text = "Great bass line", title = "Live set"), saved("2", text = "Great video"))

        assertThat(all.matching("great LIVE").map { it.id }).containsExactly("1")
        assertThat(all.matching("author2").map { it.id }).containsExactly("2")
        assertThat(all.matching("  ")).isEqualTo(all)
    }

    @Test
    fun `a Short opens as a Short`() {
        assertThat(saved("1", kind = SavedCommentTargetKind.Short).target.toVideo().isShort).isTrue()
        assertThat(saved("1").target.toVideo().isShort).isFalse()
    }
}
