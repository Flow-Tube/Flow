package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import io.github.aedev.flow.data.local.ImmersiveArtworkLook

/** Where Immersive Artwork draws in a window of [width] x [height] pixels. */
internal object ImmersiveArtGeometry {
    /** How much of a landscape window the art covers from the start edge before it fades out. */
    const val START_WIDTH_FRACTION = 0.62f

    /** The most of a tall window's height the art takes, keeping clear of the title and controls. */
    const val MAX_HEIGHT_FRACTION = 0.7f

    /** Where the art starts fading in its box, so it has melted away by the bottom edge. */
    const val FADE_START = 0.72f

    /** Fill's box beside a landscape window's details is at least this many times the window's height wide. */
    const val FILL_START_HEIGHT_RATIO = 1.25f

    /** ...but never wider than this share of the window, so the details keep their room. */
    const val FILL_START_MAX_WIDTH_FRACTION = 0.70f

    /** Where the art starts fading across its box in a landscape window: late, so most of it stays solid (#2439). */
    const val START_FADE_START = 0.85f

    /** A whole cover in a landscape window ends before the details start, so only its far edge fades. */
    const val WHOLE_START_FADE_START = 0.85f

    /** Full artwork crops a loop's sides by at most this: enough for a 9:16 Canvas to cover a 20:9 screen (#2439). */
    const val LOOP_MAX_ZOOM = 1.35f

    /** Ambient centres the cover in a band at most this many times the window's width tall. */
    const val AMBIENT_BAND_RATIO = 1.6f

    /** The share of the details side a whole cover's shade takes to come in. */
    private const val SHADE_RAMP_FRACTION = 0.2f

    /** How wide Fill's art box is at the start of a landscape window: wide enough that a square cover is barely cropped. */
    fun fillStartWidth(
        width: Int,
        height: Int,
    ): Int =
        maxOf((height * FILL_START_HEIGHT_RATIO).toInt(), (width * START_WIDTH_FRACTION).toInt())
            .coerceAtMost((width * FILL_START_MAX_WIDTH_FRACTION).toInt())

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

    /**
     * Whether a whole cover at the top of a [width] x [height] window leaves room on both sides of it, as on a tablet
     * or in a landscape full screen, where Reflection's mirror is no wider than the cover (#2439).
     */
    fun coverLeavesSides(
        width: Int,
        height: Int,
    ): Boolean = wholeCoverSide(width, height, atStart = false) < width

    /**
     * Where Immersive's shade comes in across a landscape window, measured from the art's side: from nothing at
     * the first value to its full strength at the last. It comes in exactly where Fill's art fades out, or past
     * the whole cover's edge, so the art itself is never darkened and the shade has no edge of its own (#2439).
     */
    fun landscapeShadeRamp(
        width: Int,
        height: Int,
        look: ImmersiveArtworkLook,
    ): IntRange {
        if (look.fills()) {
            val art = fillStartWidth(width, height)
            return (art * START_FADE_START).toInt()..art
        }
        val cover = wholeCoverSide(width, height, atStart = true)
        return cover..cover + ((width - cover) * SHADE_RAMP_FRACTION).toInt()
    }

    /**
     * Ambient's art of [aspect] (width over height; unknown takes a square) in a tall window: whole, as wide as fits,
     * centred in a band from the top as tall as [AMBIENT_BAND_RATIO] widths, or the window if it is shorter.
     */
    fun ambientRect(
        width: Int,
        height: Int,
        aspect: Float,
    ): IntRect {
        val shape = if (aspect > 0f) aspect else 1f
        val band = minOf(height, (width * AMBIENT_BAND_RATIO).toInt())
        val itemWidth = minOf(width.toFloat(), band * shape).toInt()
        val itemHeight = minOf(band, (itemWidth / shape).toInt())
        return IntRect(IntOffset((width - itemWidth) / 2, (band - itemHeight) / 2), IntSize(itemWidth, itemHeight))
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

    /**
     * The art box Fill crops its still into: the top [fillHeight] of a tall window, or all of it for Full artwork,
     * and the [atStart] side of a landscape one.
     */
    fun fillStillRect(
        width: Int,
        height: Int,
        fillScreen: Boolean,
        atStart: Boolean = false,
    ): IntRect =
        when {
            atStart -> IntRect(0, 0, fillStartWidth(width, height), height)
            fillScreen -> IntRect(0, 0, width, height)
            else -> IntRect(0, 0, width, fillHeight(width, height))
        }

    /**
     * A loop of [aspect] under Fill: full width at its own height from the top of a tall window, so only a loop
     * taller than the window is cropped. A loop shorter than the still's box, such as a square loop or a music
     * video, fills that box as the still does, since a band of ground would show under it. Full artwork grows the
     * loop towards the whole screen by at most [LOOP_MAX_ZOOM], cropping its sides, and one that ends above the
     * bottom melts into what is behind it (#2439). Beside a landscape window's details, and for an unknown aspect,
     * it takes the still's box.
     */
    fun fillLoopRect(
        width: Int,
        height: Int,
        aspect: Float,
        fillScreen: Boolean,
        atStart: Boolean = false,
    ): IntRect {
        val still = fillStillRect(width, height, fillScreen, atStart)
        if (aspect <= 0f || atStart) return still
        val zoom = if (fillScreen) LOOP_MAX_ZOOM else 1f
        val smallest = if (fillScreen) fillHeight(width, height) else still.height
        return IntRect(0, 0, width, minOf(height, maxOf(smallest, (width / aspect * zoom).toInt())))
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
