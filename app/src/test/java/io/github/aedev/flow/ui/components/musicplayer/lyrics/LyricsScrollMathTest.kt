package io.github.aedev.flow.ui.components.musicplayer.lyrics

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.lyrics.LyricsEntry
import org.junit.Test

class LyricsScrollMathTest {
    private val metrics = LyricsRowMetrics(lineHeightPx = 68f, indicatorHeightPx = 72f, gapPx = 16f)
    private val items = (0 until 6).map { LyricsListItem.Line(it, LyricsEntry(it * 1_000L, "line $it")) }

    @Test
    fun `a scrolled list still moves rows to targets that change`() {
        assertThat(lyricsRowMove(isInitialLayout = false, motionEnabled = true, autoScroll = false)).isEqualTo(LyricsRowMove.FOLLOW)
    }

    @Test
    fun `a line change cascades while the panel follows the song`() {
        assertThat(lyricsRowMove(isInitialLayout = false, motionEnabled = true, autoScroll = true)).isEqualTo(LyricsRowMove.CASCADE)
    }

    @Test
    fun `the first layout and reduced motion snap`() {
        assertThat(lyricsRowMove(isInitialLayout = true, motionEnabled = true, autoScroll = false)).isEqualTo(LyricsRowMove.SNAP)
        assertThat(lyricsRowMove(isInitialLayout = false, motionEnabled = false, autoScroll = true)).isEqualTo(LyricsRowMove.SNAP)
    }

    @Test
    fun `a row measured taller than the guess pushes only the rows after it`() {
        val guessed = lyricsRowOffsets(items, heights = mapOf(0 to 68, 1 to 68), activeIndex = 0, metrics = metrics)
        val measured = lyricsRowOffsets(items, heights = mapOf(0 to 68, 1 to 68, 2 to 110), activeIndex = 0, metrics = metrics)

        assertThat(measured[2]).isEqualTo(guessed[2])
        assertThat(measured[3]!! - guessed[3]!!).isEqualTo(42f)
        assertThat(measured[5]!! - guessed[5]!!).isEqualTo(42f)
    }

    @Test
    fun `a row above the active one measured taller moves only itself and the rows above it`() {
        val guessed = lyricsRowOffsets(items, heights = emptyMap(), activeIndex = 4, metrics = metrics)
        val measured = lyricsRowOffsets(items, heights = mapOf(2 to 110), activeIndex = 4, metrics = metrics)

        assertThat(measured[3]).isEqualTo(guessed[3])
        assertThat(guessed[2]!! - measured[2]!!).isEqualTo(42f)
        assertThat(guessed[0]!! - measured[0]!!).isEqualTo(42f)
    }

    @Test
    fun `dragged up as far as it goes, the last row stops at the anchor`() {
        val offsets = lyricsRowOffsets(items, heights = mapOf(4 to 110), activeIndex = 1, metrics = metrics)

        val min = lyricsMinScrollOffset(offsets, items.size)

        assertThat(offsets[5]!! + min).isEqualTo(0f)
    }

    @Test
    fun `dragged down as far as it goes, the first row stops at the anchor`() {
        val offsets = lyricsRowOffsets(items, heights = emptyMap(), activeIndex = 4, metrics = metrics)

        val max = lyricsMaxScrollOffset(offsets)

        assertThat(offsets[0]!! + max).isEqualTo(0f)
    }

    @Test
    fun `following the song is inside the limits for every active row`() {
        items.indices.forEach { active ->
            val offsets = lyricsRowOffsets(items, heights = emptyMap(), activeIndex = active, metrics = metrics)

            assertThat(lyricsMinScrollOffset(offsets, items.size)).isAtMost(0f)
            assertThat(lyricsMaxScrollOffset(offsets)).isAtLeast(0f)
        }
    }

    @Test
    fun `on the last line or the first, the list cannot move past it`() {
        val atEnd = lyricsRowOffsets(items, heights = emptyMap(), activeIndex = 5, metrics = metrics)
        val atStart = lyricsRowOffsets(items, heights = emptyMap(), activeIndex = 0, metrics = metrics)

        assertThat(lyricsMinScrollOffset(atEnd, items.size)).isEqualTo(0f)
        assertThat(lyricsMaxScrollOffset(atStart)).isEqualTo(0f)
    }

    @Test
    fun `no rows, no scrolling`() {
        assertThat(lyricsMinScrollOffset(emptyMap(), 0)).isEqualTo(0f)
        assertThat(lyricsMaxScrollOffset(emptyMap())).isEqualTo(0f)
    }

    @Test
    fun `the rows in range are the ones whose top lies within the padding`() {
        val offsets = mapOf(0 to -200f, 1 to -100f, 2 to 0f, 3 to 100f, 4 to 200f, 5 to 300f)

        val rows = visible(offsets, scrollOffset = 0f, viewport = 150f, padding = 120f)

        assertThat(rows).isEqualTo(1..4)
    }

    @Test
    fun `scrolling moves the range with the rows`() {
        val offsets = mapOf(0 to -200f, 1 to -100f, 2 to 0f, 3 to 100f, 4 to 200f, 5 to 300f)

        assertThat(visible(offsets, scrollOffset = -150f, viewport = 150f, padding = 120f)).isEqualTo(3..5)
    }

    @Test
    fun `an unmeasured row is assumed a fallback line from the active one`() {
        val rows = visible(emptyMap(), scrollOffset = 0f, viewport = 100f, padding = 80f, activeIndex = 2)

        assertThat(rows).isEqualTo(1..4)
    }

    @Test
    fun `nothing in range gives an empty range`() {
        assertThat(visible(mapOf(0 to 0f), scrollOffset = -10_000f, viewport = 100f, padding = 10f)).isEqualTo(IntRange.EMPTY)
        assertThat(visible(emptyMap(), scrollOffset = 0f, viewport = 100f, padding = 10f, itemCount = 0)).isEqualTo(IntRange.EMPTY)
    }

    private fun visible(
        offsets: Map<Int, Float>,
        scrollOffset: Float,
        viewport: Float,
        padding: Float,
        activeIndex: Int = 2,
        itemCount: Int = 6,
    ) = lyricsVisibleRows(
        itemCount = itemCount,
        activeIndex = activeIndex,
        offsets = offsets,
        fallbackLineHeightPx = 68f,
        scrollOffset = scrollOffset,
        anchorY = 0f,
        viewportHeightPx = viewport,
        paddingPx = padding,
    )
}
