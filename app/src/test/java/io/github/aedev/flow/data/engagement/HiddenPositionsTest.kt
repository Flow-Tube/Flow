package io.github.aedev.flow.data.engagement

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class HiddenPositionsTest {
    private val list = listOf(video("a"), video("b"), video("c"), video("d"))

    @Test
    fun `a hidden video comes back where it was`() {
        val hidden = HiddenPositions()
        val without = hidden.hide(list, "c")

        assertThat(without.map { it.id }).containsExactly("a", "b", "d").inOrder()
        assertThat(hidden.restore(without, video("c")).map { it.id }).containsExactly("a", "b", "c", "d").inOrder()
    }

    @Test
    fun `a list that shrank since takes it at its end`() {
        val hidden = HiddenPositions()
        hidden.hide(list, "d")

        assertThat(hidden.restore(listOf(video("a")), video("d")).map { it.id }).containsExactly("a", "d").inOrder()
    }

    @Test
    fun `a list that never held the video is left alone`() {
        val hidden = HiddenPositions()

        assertThat(hidden.restore(list, video("x"))).isEqualTo(list)
    }

    @Test
    fun `restoring twice adds the video once`() {
        val hidden = HiddenPositions()
        val restored = hidden.restore(hidden.hide(list, "b"), video("b"))

        assertThat(hidden.restore(restored, video("b"))).isEqualTo(restored)
    }

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "",
            channelId = "",
            thumbnailUrl = "",
            duration = 0,
            viewCount = 0,
            uploadDate = "",
        )
}
