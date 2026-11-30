package io.github.aedev.flow.ui.components.musicplayer.lyrics

/** Row heights to assume until a row has been measured, and the gap between main lines. */
internal class LyricsRowMetrics(
    val lineHeightPx: Float,
    val indicatorHeightPx: Float,
    val gapPx: Float,
)

/** Background vocals and instrumental breaks hug the row above them. */
private fun LyricsListItem.hugsPrevious(): Boolean =
    (this as? LyricsListItem.Line)?.entry?.isBackground == true || this is LyricsListItem.Indicator

private fun LyricsListItem.fallbackHeight(
    lineHeightPx: Float,
    metrics: LyricsRowMetrics,
): Float = if (this is LyricsListItem.Indicator) metrics.indicatorHeightPx else lineHeightPx

/** Each row's top, relative to the active row's top, in px. */
internal fun lyricsRowOffsets(
    items: List<LyricsListItem>,
    heights: Map<Int, Int>,
    activeIndex: Int,
    metrics: LyricsRowMetrics,
): Map<Int, Float> {
    val map = mutableMapOf<Int, Float>()
    if (activeIndex == -1 || items.isEmpty()) return map

    map[activeIndex] = 0f
    var currentY = 0f
    for (i in activeIndex - 1 downTo 0) {
        val item = items[i]
        val height = heights[i]?.toFloat() ?: item.fallbackHeight(metrics.lineHeightPx, metrics)
        currentY -= height + if (item.hugsPrevious()) 0f else metrics.gapPx
        map[i] = currentY
    }
    currentY = 0f
    for (i in activeIndex until items.size - 1) {
        val height = heights[i]?.toFloat() ?: items[i].fallbackHeight(metrics.lineHeightPx, metrics)
        currentY += height + if (items[i + 1].hugsPrevious()) 0f else metrics.gapPx
        map[i + 1] = currentY
    }
    return map
}

/** How a row moves to a new target offset. */
internal enum class LyricsRowMove { SNAP, CASCADE, FOLLOW }

/**
 * While the user has scrolled away, the active row is held, so a new target can only come from a
 * row measured late; the rows still follow it, or a row that wraps lands on the one below (#2422).
 */
internal fun lyricsRowMove(
    isInitialLayout: Boolean,
    motionEnabled: Boolean,
    autoScroll: Boolean,
): LyricsRowMove =
    when {
        isInitialLayout || !motionEnabled -> LyricsRowMove.SNAP
        autoScroll -> LyricsRowMove.CASCADE
        else -> LyricsRowMove.FOLLOW
    }

/**
 * How far the user may drag the list up, from the row offsets the panel places rows with: the last
 * row stops at the anchor, where a sung line sits, so the panel never scrolls into empty space (#2449).
 */
internal fun lyricsMinScrollOffset(
    offsets: Map<Int, Float>,
    itemCount: Int,
): Float = if (itemCount == 0) 0f else minOf(0f, 0f - (offsets[itemCount - 1] ?: 0f))

/** How far the user may drag the list down: the first row stops at the anchor. */
internal fun lyricsMaxScrollOffset(offsets: Map<Int, Float>): Float = maxOf(0f, 0f - (offsets[0] ?: 0f))

/**
 * The rows whose top falls within [paddingPx] of the panel at [scrollOffset]. Rows sit in index order,
 * so the rows in range are one run; an unmeasured row is assumed [fallbackLineHeightPx] per step.
 */
internal fun lyricsVisibleRows(
    itemCount: Int,
    activeIndex: Int,
    offsets: Map<Int, Float>,
    fallbackLineHeightPx: Float,
    scrollOffset: Float,
    anchorY: Float,
    viewportHeightPx: Float,
    paddingPx: Float,
): IntRange {
    var first = -1
    var last = -1
    for (index in 0 until itemCount) {
        val top = anchorY + (offsets[index] ?: ((index - activeIndex) * fallbackLineHeightPx)) + scrollOffset
        if (top > -paddingPx && top < viewportHeightPx + paddingPx) {
            if (first == -1) first = index
            last = index
        } else if (first != -1) {
            break
        }
    }
    return if (first == -1) IntRange.EMPTY else first..last
}
