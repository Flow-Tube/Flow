package io.github.aedev.flow.ui.screens.player.state

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.components.shared.CommentSortFilter
import org.junit.Test

class CommentsPlaceTest {
    @Test
    fun `a different video starts at the top with the default sort`() {
        val place = CommentsPlace()
        place.resetFor("a")
        place.sort = CommentSortFilter.NEWEST
        place.threads.toggleReplies("c1")
        val listState = place.listState

        place.resetFor("b")

        assertThat(place.videoId).isEqualTo("b")
        assertThat(place.listState).isNotSameInstanceAs(listState)
        assertThat(place.sort).isEqualTo(CommentSortFilter.TOP)
        assertThat(place.threads.isRepliesOpen("c1")).isFalse()
    }

    @Test
    fun `the same video keeps its place`() {
        val place = CommentsPlace()
        place.resetFor("a")
        place.sort = CommentSortFilter.NEWEST
        place.threads.toggleReplies("c1")
        val listState = place.listState

        place.resetFor("a")

        assertThat(place.listState).isSameInstanceAs(listState)
        assertThat(place.sort).isEqualTo(CommentSortFilter.NEWEST)
        assertThat(place.threads.isRepliesOpen("c1")).isTrue()
    }

    @Test
    fun `a new sort goes back to the top but keeps the sort`() {
        val place = CommentsPlace()
        place.resetFor("a")
        place.sort = CommentSortFilter.NEWEST
        val listState = place.listState

        place.resetScroll()

        assertThat(place.listState).isNotSameInstanceAs(listState)
        assertThat(place.sort).isEqualTo(CommentSortFilter.NEWEST)
    }

    @Test
    fun `clearing forgets the video so it opens at the top again`() {
        val place = CommentsPlace()
        place.resetFor("a")
        place.sort = CommentSortFilter.NEWEST
        val listState = place.listState

        place.clear()
        place.resetFor("a")

        assertThat(place.listState).isNotSameInstanceAs(listState)
        assertThat(place.sort).isEqualTo(CommentSortFilter.TOP)
    }
}
