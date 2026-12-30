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

    /** Where Fade's whole art starts melting towards a landscape window's details. */
    const val WHOLE_START_FADE_START = 0.6f

    /** Ambient centres its art in this much of a landscape window, from the start edge to the details. */
    const val AMBIENT_START_FRACTION = 0.5f

    /** Art wider than this is a video frame or its thumbnail, which Fade crops to a square and no further (#2439). */
    private const val WIDE_ASPECT = 1.2f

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

    /** Full width at the 3:4 of the album's tall loop, or square for wide art, unless the window is too short for it. */
    fun fillHeight(
        width: Int,
        height: Int,
        aspect: Float = 0f,
    ): Int = minOf(if (aspect > WIDE_ASPECT) width else width * 4 / 3, (height * MAX_HEIGHT_FRACTION).toInt())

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
     * Whether a whole cover in a [width] x [height] window leaves room beside its mirror, as on a tablet, where
     * Reflection's mirror is no wider than the cover (#2439).
     */
    fun coverLeavesSides(
        width: Int,
        height: Int,
        atStart: Boolean = false,
    ): Boolean = wholeCoverSide(width, height, atStart) < if (atStart) height else width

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
        if (look == ImmersiveArtworkLook.FILL) {
            val art = fillStartWidth(width, height)
            return (art * START_FADE_START).toInt()..art
        }
        val cover = wholeCoverSide(width, height, atStart = true)
        if (look == ImmersiveArtworkLook.FADE) return (cover * WHOLE_START_FADE_START).toInt()..cover
        return cover..cover + ((width - cover) * SHADE_RAMP_FRACTION).toInt()
    }

    /**
     * Ambient's art of [aspect] (width over height; unknown takes a square) in a tall window: whole, as wide as fits,
     * centred in a band from the top as tall as [AMBIENT_BAND_RATIO] widths, or the window if it is shorter. With
     * [atStart] it is centred in the start [AMBIENT_START_FRACTION] of a landscape one.
     */
    fun ambientRect(
        width: Int,
        height: Int,
        aspect: Float,
        atStart: Boolean = false,
    ): IntRect {
        val shape = if (aspect > 0f) aspect else 1f
        if (atStart) {
            val room = (width * AMBIENT_START_FRACTION).toInt()
            val wide = minOf(room.toFloat(), height * shape)
            val tall = minOf(height, (wide / shape).toInt())
            return IntRect(IntOffset((room - wide.toInt()) / 2, (height - tall) / 2), IntSize(wide.toInt(), tall))
        }
        val band = minOf(height, (width * AMBIENT_BAND_RATIO).toInt())
        val itemWidth = minOf(width.toFloat(), band * shape).toInt()
        val itemHeight = minOf(band, (itemWidth / shape).toInt())
        return IntRect(IntOffset((width - itemWidth) / 2, (band - itemHeight) / 2), IntSize(itemWidth, itemHeight))
    }

    /** Where whole art of [aspect] shows in the window: its own shape, in the room a whole square cover may take. */
    fun wholeArtRect(
        width: Int,
        height: Int,
        aspect: Float,
        atStart: Boolean,
    ): IntRect =
        if (atStart) {
            wholeLoopRect((width * START_WIDTH_FRACTION).toInt(), height, aspect, atStart = true)
        } else {
            wholeLoopRect(width, (height * MAX_HEIGHT_FRACTION).toInt(), aspect, atStart = false)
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
     * The art box Fill and Fade crop their still into: the top [fillHeight] of a tall window under Fade, all of it
     * under Fill, and the [atStart] side of a landscape one.
     */
    fun fillStillRect(
        width: Int,
        height: Int,
        fillScreen: Boolean,
        atStart: Boolean = false,
        aspect: Float = 0f,
    ): IntRect =
        when {
            atStart -> IntRect(0, 0, fillStartWidth(width, height), height)
            fillScreen -> IntRect(0, 0, width, height)
            else -> IntRect(0, 0, width, fillHeight(width, height, aspect))
        }

    /**
     * A loop of [aspect] under Fade: full width at its own height from the top of a tall window, so only a loop
     * taller than the window is cropped. A loop shorter than the still's box, such as a square loop or a music
     * video, fills that box as the still does, since a band of ground would show under it. Fill covers the whole
     * screen with any loop, cropping what does not fit (#2439). Beside a landscape window's details, and for an
     * unknown aspect, it takes the still's box.
     */
    fun fillLoopRect(
        width: Int,
        height: Int,
        aspect: Float,
        fillScreen: Boolean,
        atStart: Boolean = false,
    ): IntRect {
        val still = fillStillRect(width, height, fillScreen, atStart, aspect)
        if (aspect <= 0f || atStart || fillScreen) return still
        return IntRect(0, 0, width, minOf(height, maxOf(still.height, (width / aspect).toInt())))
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
