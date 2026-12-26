package io.github.aedev.flow.ui.components.layout.navigation

import androidx.compose.ui.util.packFloats
import io.github.aedev.flow.data.local.NavBarLabels

/** Item sizes of the floating bar, in px. */
internal data class FloatingNavMetrics(
    val iconItem: Float,
    val icon: Float,
    val labelledStart: Float,
    val iconLabelGap: Float,
    val labelledEnd: Float,
    val namedItemMin: Float,
    val namedItemPadding: Float,
    val plainItem: Float,
    val gap: Float,
)

/** Where a tab's name sits. */
internal enum class FloatingNavNames {
    /** Only the open tab is named, beside its icon. */
    BESIDE_OPEN,

    /** Every tab is named under its icon. */
    BELOW,

    /** No names. */
    NONE,
}

/** The bar at rest: each item's width and start. */
internal data class FloatingNavGeometry(
    val widths: List<Float>,
    val starts: List<Float>,
    val names: FloatingNavNames,
    val width: Float,
) {
    /** The item whose centre is nearest [x], ignoring items folded away. */
    fun itemAt(x: Float): Int {
        var best = 0
        var bestDistance = Float.MAX_VALUE
        widths.forEachIndexed { index, width ->
            if (width <= 0f) return@forEachIndexed
            val distance = kotlin.math.abs(x - (starts[index] + width / 2f))
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
        }
        return best
    }
}

/**
 * Lays out [nameWidths.size] tabs with [open] open inside [maxWidth]. The open tab's name goes beside its
 * icon when [labels] allows it and it fits, else the tab shows its icon alone. [collapsed] folds the bar
 * down to the open tab's icon.
 */
internal fun floatingNavGeometry(
    nameWidths: List<Float>,
    open: Int,
    labels: NavBarLabels,
    maxWidth: Float,
    collapsed: Boolean,
    metrics: FloatingNavMetrics,
): FloatingNavGeometry {
    val count = nameWidths.size
    val (widths, names) =
        when {
            collapsed -> List(count) { if (it == open) metrics.iconItem else 0f } to FloatingNavNames.NONE
            labels == NavBarLabels.ALWAYS -> namedBelow(nameWidths, maxWidth, metrics) to FloatingNavNames.BELOW
            labels == NavBarLabels.SELECTED -> nameBesideOpen(nameWidths, open, maxWidth, metrics)
            else -> plain(count, maxWidth, metrics) to FloatingNavNames.NONE
        }
    val starts = ArrayList<Float>(count)
    var x = 0f
    widths.forEachIndexed { index, width ->
        starts += x
        x += width
        if (index < count - 1 && width > 0f && widths.drop(index + 1).any { it > 0f }) x += metrics.gap
    }
    return FloatingNavGeometry(widths, starts, names, x)
}

/**
 * Where an indicator edge at tab [position] falls over items placed at [starts], [widths] wide: the item's start,
 * or its end when [end]. A fractional position blends the two items it lies between, so the indicator follows
 * them while they resize, and a position past either end carries on by that end item's width per tab.
 */
internal fun indicatorEdge(
    position: Float,
    starts: FloatArray,
    widths: FloatArray,
    end: Boolean,
): Float {
    val last = starts.lastIndex

    fun edge(index: Int): Float = if (end) starts[index] + widths[index] else starts[index]
    return when {
        position <= 0f -> {
            edge(0) + position * widths[0]
        }

        position >= last -> {
            edge(last) + (position - last) * widths[last]
        }

        else -> {
            val index = position.toInt()
            edge(index) + (edge(index + 1) - edge(index)) * (position - index)
        }
    }
}

/**
 * The indicator from [start] to [end] kept inside the row, 0 to [total], and at least [minWidth] wide. An
 * overshoot at either end presses against it instead of running into the bar's rounded end. Packed with
 * [packFloats].
 */
internal fun fitIndicator(
    start: Float,
    end: Float,
    total: Float,
    minWidth: Float,
): Long {
    var from = minOf(start, end).coerceAtLeast(0f)
    var to = maxOf(start, end).coerceAtMost(total)
    if (to - from < minWidth) {
        if (from + minWidth <= total) {
            to = from + minWidth
        } else {
            to = total
            from = maxOf(0f, total - minWidth)
        }
    }
    return packFloats(from, to)
}

private fun totalWidth(
    widths: List<Float>,
    metrics: FloatingNavMetrics,
): Float = widths.sum() + metrics.gap * (widths.size - 1).coerceAtLeast(0)

private fun nameBesideOpen(
    nameWidths: List<Float>,
    open: Int,
    maxWidth: Float,
    metrics: FloatingNavMetrics,
): Pair<List<Float>, FloatingNavNames> {
    val openWidth = metrics.labelledStart + metrics.icon + metrics.iconLabelGap + nameWidths[open] + metrics.labelledEnd
    val named = nameWidths.indices.map { if (it == open) openWidth else metrics.iconItem }
    if (totalWidth(named, metrics) <= maxWidth) return named to FloatingNavNames.BESIDE_OPEN
    return plain(nameWidths.size, maxWidth, metrics) to FloatingNavNames.NONE
}

private fun namedBelow(
    nameWidths: List<Float>,
    maxWidth: Float,
    metrics: FloatingNavMetrics,
): List<Float> {
    val natural = nameWidths.map { maxOf(metrics.namedItemMin, it + metrics.namedItemPadding) }
    if (totalWidth(natural, metrics) <= maxWidth) return natural
    val share = (maxWidth - metrics.gap * (nameWidths.size - 1)) / nameWidths.size
    return List(nameWidths.size) { maxOf(metrics.iconItem, share) }
}

private fun plain(
    count: Int,
    maxWidth: Float,
    metrics: FloatingNavMetrics,
): List<Float> {
    val roomy = List(count) { metrics.plainItem }
    return if (totalWidth(roomy, metrics) <= maxWidth) roomy else List(count) { metrics.iconItem }
}
