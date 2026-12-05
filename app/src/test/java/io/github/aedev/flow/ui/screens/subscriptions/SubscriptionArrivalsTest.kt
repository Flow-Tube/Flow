package io.github.aedev.flow.ui.screens.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class SubscriptionArrivalsTest {
    @Test
    fun `an empty screen shows the list at once`() {
        val arrivals = holdNewArrivals(shown = emptyList(), incoming = listOf(row("a")))

        assertThat(arrivals.shown.map { it.id }).containsExactly("a")
        assertThat(arrivals.held).isNull()
    }

    @Test
    fun `updates to rows on screen apply at once`() {
        val arrivals = holdNewArrivals(shown = listOf(row("a"), row("b")), incoming = listOf(row("a", duration = 754), row("b")))

        assertThat(arrivals.shown.first().duration).isEqualTo(754)
        assertThat(arrivals.held).isNull()
    }

    @Test
    fun `a new upload is held and the rows on screen still update`() {
        val arrivals =
            holdNewArrivals(
                shown = listOf(row("a"), row("b")),
                incoming = listOf(row("new"), row("a", duration = 754), row("b")),
            )

        assertThat(arrivals.shown.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(arrivals.shown.first().duration).isEqualTo(754)
        assertThat(arrivals.held!!.map { it.id }).containsExactly("new", "a", "b").inOrder()
    }

    @Test
    fun `a removed row leaves at once`() {
        val arrivals = holdNewArrivals(shown = listOf(row("a"), row("b")), incoming = listOf(row("a")))

        assertThat(arrivals.shown.map { it.id }).containsExactly("a")
        assertThat(arrivals.held).isNull()
    }

    private fun row(
        id: String,
        duration: Int = 0,
    ) = Video(
        id = id,
        title = "Video $id",
        channelName = "Channel",
        channelId = "UCchannel",
        thumbnailUrl = "",
        duration = duration,
        viewCount = 0,
        uploadDate = "",
    )
}
