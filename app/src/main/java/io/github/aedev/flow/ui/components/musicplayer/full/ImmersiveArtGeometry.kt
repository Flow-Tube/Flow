package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize

/** Where Immersive Artwork draws in a window of [width] x [height] pixels. */
internal object ImmersiveArtGeometry {
    /** How much of a landscape window the art covers from the start edge before it fades out. */
    const val START_WIDTH_FRACTION = 0.62f

    /** The most of a tall window's height the art takes, keeping clear of the title and controls. */
    const val MAX_HEIGHT_FRACTION = 0.7f

    /** Where the art starts fading in its box, so it has melted away by the bottom edge. */
    const val FADE_START = 0.72f

    /** Where the art starts fading across its box in a landscape window. */
    const val START_FADE_START = 0.50f

    /** A whole cover in a landscape window ends before the details start, so only its far edge fades. */
    const val WHOLE_START_FADE_START = 0.85f

    /** Full width at the 3:4 of the album's tall loop, unless the window is too short for it. */
    fun fillHeight(
        width: Int,
        height: Int,
    ): Int = minOf(width * 4 / 3, (height * MAX_HEIGHT_FRACTION).toInt())

    /**
     * The square a whole still cover takes: full width at the top of a tall window, the window's height at the
     * start of a landscape one, never past the space [fillHeight] or [START_WIDTH_FRACTION] leaves the art.
     */
    fun wholeCoverSide(
        width: Int,
        height: Int,
        atStart: Boolean,
    ): Int =
        if (atStart) {
            minOf(height, (width * START_WIDTH_FRACTION).toInt())
        } else {
            minOf(width, (height * MAX_HEIGHT_FRACTION).toInt())
        }

    /** Centred across a tall window and down a landscape one, so a capped square never hugs one side. */
    fun wholeCoverOffset(
        width: Int,
        height: Int,
        atStart: Boolean,
    ): IntOffset {
        val side = wholeCoverSide(width, height, atStart)
        return if (atStart) IntOffset(0, (height - side) / 2) else IntOffset((width - side) / 2, 0)
    }

    /** The still's square in an art box of [width] x [height]: as large as fits, at the top of a tall box or the start of a wide one. */
    fun wholeStillRect(
        width: Int,
        height: Int,
        atStart: Boolean,
    ): IntRect = placed(width, height, minOf(width, height), minOf(width, height), atStart)

    /** A loop of [aspect] (width over height) shown whole in the same box; an unknown aspect takes the still's square. */
    fun wholeLoopRect(
        width: Int,
        height: Int,
        aspect: Float,
        atStart: Boolean,
    ): IntRect {
        if (aspect <= 0f) return wholeStillRect(width, height, atStart)
        val loopWidth = minOf(width.toFloat(), height * aspect)
        return placed(width, height, loopWidth.toInt(), (loopWidth / aspect).toInt(), atStart)
    }

    private fun placed(
        width: Int,
        height: Int,
        itemWidth: Int,
        itemHeight: Int,
        atStart: Boolean,
    ): IntRect {
        val offset = if (atStart) IntOffset(0, (height - itemHeight) / 2) else IntOffset((width - itemWidth) / 2, 0)
        return IntRect(offset, IntSize(itemWidth, itemHeight))
    }
}
