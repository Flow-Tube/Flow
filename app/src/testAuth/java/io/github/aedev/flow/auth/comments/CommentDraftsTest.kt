package io.github.aedev.flow.auth.comments

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.ui.components.shared.CommentComposerTarget
import org.junit.Test

class CommentDraftsTest {
    private fun comment(id: String) = Comment(id = id, author = "", authorThumbnail = "", text = "", likeCount = 0, publishedTime = "")

    @Test
    fun `a draft stays with what it was written for`() {
        val drafts = CommentDrafts()
        val onVideo = CommentComposerTarget("video")
        val reply = CommentComposerTarget("video", replyTo = comment("a"))
        val edit = CommentComposerTarget("video", editing = comment("a"))

        drafts[onVideo.key] = "a comment"
        drafts[reply.key] = "a reply"

        assertThat(drafts[onVideo.key]).isEqualTo("a comment")
        assertThat(drafts[reply.key]).isEqualTo("a reply")
        assertThat(drafts[edit.key]).isNull()
        assertThat(drafts[CommentComposerTarget("other").key]).isNull()
    }

    @Test
    fun `an emptied draft is gone, and only the latest are kept`() {
        val drafts = CommentDrafts()
        drafts["video"] = "text"
        drafts["video"] = " "
        repeat(40) { drafts["v$it"] = "text $it" }

        assertThat(drafts["video"]).isNull()
        assertThat(drafts["v0"]).isNull()
        assertThat(drafts["v39"]).isEqualTo("text 39")
    }
}
