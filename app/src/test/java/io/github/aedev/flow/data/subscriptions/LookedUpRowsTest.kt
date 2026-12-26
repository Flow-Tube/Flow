package io.github.aedev.flow.data.subscriptions

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class LookedUpRowsTest {
    @Test
    fun `a list read before the lookup gets its length back`() {
        val rows = LookedUpRows()
        rows.remember(listOf(row("a", duration = 754)))

        val filled = rows.fillMissing(listOf(row("a"), row("b")))

        assertThat(filled.map { it.duration }).containsExactly(754, 0).inOrder()
    }

    @Test
    fun `a length the list already has is kept`() {
        val rows = LookedUpRows()
        rows.remember(listOf(row("a", duration = 754)))

        assertThat(rows.fillMissing(listOf(row("a", duration = 60))).single().duration).isEqualTo(60)
    }

    @Test
    fun `filling keeps the lookups for the next list`() {
        val rows = LookedUpRows()
        rows.remember(listOf(row("a", duration = 754)))

        rows.fillMissing(listOf(row("a")))

        assertThat(rows.fillMissing(listOf(row("a"))).single().duration).isEqualTo(754)
    }

    @Test
    fun `a write takes the lookup as the stored row would have it, once`() {
        val rows = LookedUpRows()
        rows.remember(listOf(row("a", duration = 754).copy(isLive = false, uploadDate = "Streamed 2 hours ago")))

        val written = rows.takeInto(listOf(row("a").copy(isLive = true, uploadDate = "2 hours ago"), row("b")))

        assertThat(written[0].duration).isEqualTo(754)
        assertThat(written[0].isLive).isFalse()
        assertThat(written[0].uploadDate).isEqualTo("Streamed 2 hours ago")
        assertThat(written[1].duration).isEqualTo(0)
        assertThat(rows.takeInto(listOf(row("a"))).single().duration).isEqualTo(0)
    }

    @Test
    fun `only the newest lookups are held`() {
        val rows = LookedUpRows(capacity = 2)
        rows.remember(listOf(row("a", 1), row("b", 2)))
        rows.remember(listOf(row("c", 3)))

        assertThat(rows.fillMissing(listOf(row("a"), row("b"), row("c"))).map { it.duration }).containsExactly(0, 2, 3).inOrder()
    }

    @Test
    fun `clear drops everything`() {
        val rows = LookedUpRows()
        rows.remember(listOf(row("a", 1)))

        rows.clear()

        assertThat(rows.fillMissing(listOf(row("a"))).single().duration).isEqualTo(0)
    }

    private fun row(
        id: String,
        duration: Int = 0,
    ) = Video(
        id = id,
        title = "Video $id",
        channelName = "Channel",
        channelId = "channel",
        thumbnailUrl = "",
        duration = duration,
        viewCount = 0,
        uploadDate = "",
    )
}
