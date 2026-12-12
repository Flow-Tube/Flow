package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuAction
import io.github.aedev.flow.data.model.CommentMenuKind
import org.junit.Test

class CommentEditsTest {
    private fun comment(
        id: String,
        author: String = "UC$id",
        pinned: Boolean = false,
    ) = Comment(
        id = id,
        author = id,
        authorThumbnail = "",
        text = id,
        likeCount = 0,
        publishedTime = "",
        isPinned = pinned,
        authorChannelId = author,
        menuActions = listOf(CommentMenuAction("Pin", CommentMenuKind.PIN, "PIN-$id")),
    )

    @Test
    fun `pinning moves the comment to the top and unpins the old one`() {
        val list = listOf(comment("a", pinned = true), comment("b"), comment("c"))

        val shown = list.withEdits(CommentEdits().after(list[2], CommentMenuKind.PIN))

        assertThat(shown.map { it.id }).containsExactly("c", "a", "b").inOrder()
        assertThat(shown.map { it.isPinned }).containsExactly(true, false, false).inOrder()
        assertThat(shown.first().menuActions).isEmpty()
    }

    @Test
    fun `removing a comment or hiding its author takes it out, replies included`() {
        val thread = comment("a").copy(replies = listOf(comment("r", author = "UCspam")))
        val list = listOf(thread, comment("b"), comment("s", author = "UCspam"))

        val edits = CommentEdits().after(list[1], CommentMenuKind.DELETE).after(list[2], CommentMenuKind.HIDE_AUTHOR)
        val shown = list.withEdits(edits)

        assertThat(shown.map { it.id }).containsExactly("a")
        assertThat(shown.single().replies).isEmpty()
    }

    @Test
    fun `a heart shows at once and nothing changes without edits`() {
        val list = listOf(comment("a"))

        assertThat(list.withEdits(CommentEdits(hearted = mapOf("a" to true))).single().isHearted).isTrue()
        assertThat(list.withEdits(CommentEdits())).isSameInstanceAs(list)
    }
}
