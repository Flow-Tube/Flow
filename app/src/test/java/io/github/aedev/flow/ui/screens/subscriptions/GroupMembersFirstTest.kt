package io.github.aedev.flow.ui.screens.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Channel
import org.junit.Test

/** The group editor lists the group's own channels before the rest of the subscriptions (#2114). */
class GroupMembersFirstTest {
    private val subscribed = listOf("UCa", "UCb", "UCc", "UCd", "UCe").map(::channel)

    private fun channel(id: String) = Channel(id = id, name = id, thumbnailUrl = "", subscriberCount = 0L)

    private fun ids(channels: List<Channel>) = channels.map { it.id }

    @Test
    fun `members come first and both parts keep subscription order`() {
        val ordered = groupMembersFirst(subscribed, setOf("UCe", "UCb"))
        assertThat(ids(ordered)).containsExactly("UCb", "UCe", "UCa", "UCc", "UCd").inOrder()
    }

    @Test
    fun `a new group keeps subscription order`() {
        assertThat(groupMembersFirst(subscribed, emptySet())).isSameInstanceAs(subscribed)
    }

    @Test
    fun `members no longer subscribed are skipped`() {
        val ordered = groupMembersFirst(subscribed, setOf("UCd", "UCgone"))
        assertThat(ids(ordered)).containsExactly("UCd", "UCa", "UCb", "UCc", "UCe").inOrder()
    }

    @Test
    fun `a group holding every channel keeps subscription order`() {
        val ordered = groupMembersFirst(subscribed, ids(subscribed).toSet())
        assertThat(ids(ordered)).containsExactlyElementsIn(ids(subscribed)).inOrder()
    }
}
