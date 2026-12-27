package io.github.aedev.flow.ui.components.shared

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentEditText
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

    private fun posted(
        id: String,
        replyTo: String? = null,
    ) = PostedComment("video", replyTo, comment(id))

    @Test
    fun `a posted comment shows first, under the pinned one, until the list holds it`() {
        val list = listOf(comment("pin", pinned = true), comment("a"))

        assertThat(list.withPosted(listOf(posted("n1"), posted("n2"))).map { it.id }).containsExactly("pin", "n2", "n1", "a").inOrder()
        assertThat(list.withPosted(listOf(posted("a"))).map { it.id }).containsExactly("pin", "a").inOrder()
        assertThat(emptyList<Comment>().withPosted(listOf(posted("n1"))).map { it.id }).containsExactly("n1")
    }

    @Test
    fun `a posted reply ends its thread, and a thread still to load only counts it`() {
        val loaded = comment("a").copy(replies = listOf(comment("a.1")), replyCount = 1)
        val unloaded = comment("b").copy(replyCount = 4, continuationToken = "more")
        val replies = listOf(posted("a.2", "a"), posted("b.9", "b"), posted("c.1", "c"))

        val (a, b, c) = listOf(loaded, unloaded, comment("c")).withPosted(replies)

        assertThat(a.replies.map { it.id }).containsExactly("a.1", "a.2").inOrder()
        assertThat(a.replyCount).isEqualTo(2)
        assertThat(b.replies).isEmpty()
        assertThat(b.replyCount).isEqualTo(5)
        assertThat(c.replies.map { it.id }).containsExactly("c.1")
    }

    @Test
    fun `an edited comment shows its new text and is edited again from it`() {
        val edit = CommentMenuAction("Edit", CommentMenuKind.EDIT, "PARAMS", edit = CommentEditText("a", isReply = false))
        val list = listOf(comment("a").copy(menuActions = listOf(edit)))

        val shown = list.withEdits(CommentEdits(rewritten = mapOf("a" to CommentText("new", null)))).single()

        assertThat(shown.text).isEqualTo("new")
        assertThat(
            shown.menuActions
                .single()
                .edit
                ?.text,
        ).isEqualTo("new")
    }

    @Test
    fun `the total follows a posted comment, its reply and a deleted thread`() {
        val thread = comment("a").copy(replies = listOf(comment("r")), replyCount = 1)
        val read = listOf(thread, comment("b"))

        val added = read.withPosted(listOf(posted("mine"), posted("answer", replyTo = "b")))
        val withoutReply = read.withEdits(CommentEdits(removed = setOf("r")))
        val withoutThread = read.withEdits(CommentEdits(removed = setOf("a")))

        assertThat("3".adjustedTotal(read, added)).isEqualTo("5")
        assertThat("3".adjustedTotal(read, withoutReply)).isEqualTo("2")
        assertThat("3".adjustedTotal(read, withoutThread)).isEqualTo("1")
        assertThat("1.2K".adjustedTotal(read, added)).isEqualTo("1.2K")
    }
}
