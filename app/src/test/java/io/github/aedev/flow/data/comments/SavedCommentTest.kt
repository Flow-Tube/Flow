package io.github.aedev.flow.data.comments

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentImage
import io.github.aedev.flow.innertube.pages.renderer.CommunityPost
import org.junit.Test

class SavedCommentTest {
    private val now = 1_760_000_000_000L
    private val day = 86_400_000L
    private val target = SavedCommentTarget(id = "video", kind = SavedCommentTargetKind.Short, title = "Title", durationSeconds = 42)

    private fun comment(published: String = "2 days ago") =
        Comment(
            id = "c1",
            author = "@someone",
            authorThumbnail = "avatar",
            text = "words",
            likeCount = 12,
            publishedTime = published,
            authorChannelId = "UC1",
            image = CommentImage("gif", 10, 20),
        )

    @Test
    fun `a saved comment survives its row`() {
        val saved = comment().toSavedComment(target, language = "en", nowMs = now)

        assertThat(saved.toEntity().toSavedComment()).isEqualTo(saved)
        assertThat(saved.likeCountText).isEqualTo("12")
        assertThat(saved.publishedAt).isEqualTo(now - 2 * day)
    }

    @Test
    fun `an edited comment still has a readable age`() {
        val saved = comment("2 days ago (edited)").toSavedComment(target, language = "en", nowMs = now)

        assertThat(saved.publishedAt).isEqualTo(now - 2 * day)
        assertThat(saved.publishedText).isEqualTo("2 days ago (edited)")
    }

    @Test
    fun `an age that cannot be read keeps YouTube's words`() {
        val saved = comment("some time").toSavedComment(target, language = "en", nowMs = now)

        assertThat(saved.publishedAt).isNull()
        assertThat(saved.toComment(now).publishedTime).isEqualTo("some time")
    }

    @Test
    fun `a kind from a newer version reads as a video`() {
        val entity = comment().toSavedComment(target, language = "en", nowMs = now).toEntity()

        assertThat(
            entity
                .copy(targetKind = "Podcast")
                .toSavedComment()
                .target.kind,
        ).isEqualTo(SavedCommentTargetKind.Video)
    }

    @Test
    fun `a post is named by its first written line`() {
        val post =
            CommunityPost(
                id = "post",
                authorName = "Channel",
                authorAvatarUrl = "avatar",
                text = "\n  First line \nSecond",
                attachment = null,
                likeCountText = "",
                commentCountText = "",
                commentEndpointParams = null,
                publishedTimeText = "",
            )

        assertThat(post.toSavedCommentTarget().title).isEqualTo("First line")
    }
}
