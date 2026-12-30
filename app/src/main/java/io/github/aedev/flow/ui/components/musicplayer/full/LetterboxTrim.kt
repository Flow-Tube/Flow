package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.PlayerView
import kotlin.math.ceil

/** The bars at a frame's top and bottom, and at its sides, each as a share of the frame at one edge. */
@Immutable
internal data class FrameBars(
    val rows: Float = 0f,
    val columns: Float = 0f,
) {
    /** The shape of the picture between the bars of a frame of [aspect]; an unknown aspect stays unknown. */
    fun pictureAspect(aspect: Float): Float = aspect * (1f - 2f * columns) / (1f - 2f * rows)

    /** The bars both samples agree on, so a dark scene in one of them never crops picture. */
    fun common(other: FrameBars): FrameBars = FrameBars(minOf(rows, other.rows), minOf(columns, other.columns))

    companion object {
        val NONE = FrameBars()
    }
}

/**
 * Black bars baked into a music video's frames, such as a film's letterbox or an old clip's side bars, which would
 * otherwise show as dark bands. They are measured on small copies of a clip's frames, not watched frame by frame.
 */
internal object LetterboxTrim {
    /** Samples along the edge being measured, enough to see a bar of half a percent (#2439), and across it. */
    const val SAMPLE_LENGTH = 360
    const val SAMPLE_ACROSS = 32

    /** The brightest a row can be and still count as part of a bar. */
    private const val BAR_LUMA = 28

    /** The brightest a thin bar can be, so a picture's own dim border is not taken for one. */
    private const val BLACK_LUMA = 16

    /** A frame with nothing brighter than this is a dark scene, which can't tell bars from picture. */
    private const val CONTENT_LUMA = 56

    /** A bar ends at once, unlike a picture darkening towards its edge: this bright within [SHARP_SPAN] samples. */
    private const val SHARP_LUMA = 40
    private const val SHARP_SPAN = 4

    /** A dark edge thinner than this is left alone unless it is black, and one wider is the picture's own dark part. */
    private const val MIN_EDGE = 0.02f
    private const val MIN_BLACK_EDGE = 0.005f
    private const val MAX_EDGE = 0.2f

    /** The widest side bar: an upright clip in a 16:9 frame. */
    private const val MAX_SIDE_EDGE = 0.35f

    /** Two bars further apart than this are one bar and a dark scene. */
    private const val MAX_UNEVEN = 0.035f

    /** Never zoom in further than this to hide bars. */
    const val MAX_ZOOM = 1.6f

    /**
     * The share of the frame's height to leave out at each edge, from its rows' brightness top to bottom, so both bars
     * go: the thicker one, as an encoded letterbox is often a little uneven, and one sample row more, since the row
     * where bar and picture blend still reads as picture. A frame needs both edges dark to have bars, and an edge far
     * darker than the other is the picture's own dark part, so the thinner one is used then. 0 for none, null when the
     * frame is too dark to say.
     */
    fun barFraction(rowLuma: IntArray): Float? {
        if (tooDark(rowLuma)) return null
        return barOf(rowLuma, BAR_LUMA, MIN_EDGE, MAX_EDGE) ?: barOf(rowLuma, BLACK_LUMA, MIN_BLACK_EDGE, MAX_EDGE) ?: 0f
    }

    /** [barFraction] for side bars, from the columns' brightness: only black ones, as a stage is often dark at its sides. */
    fun sideFraction(columnLuma: IntArray): Float? {
        if (tooDark(columnLuma)) return null
        return barOf(columnLuma, BLACK_LUMA, MIN_BLACK_EDGE, MAX_SIDE_EDGE) ?: 0f
    }

    private fun tooDark(luma: IntArray): Boolean = luma.isEmpty() || luma.max() < CONTENT_LUMA

    private fun barOf(
        luma: IntArray,
        limit: Int,
        minEdge: Float,
        maxEdge: Float,
    ): Float? {
        val count = luma.size
        val first = luma.indexOfFirst { it > limit }
        val last = luma.indexOfLast { it > limit }
        val end = count - 1 - last
        val thin = minOf(first, end)
        if (thin.toFloat() / count !in minEdge..maxEdge) return null
        val inside = if (first <= end) first until minOf(count, first + SHARP_SPAN) else maxOf(0, last - SHARP_SPAN + 1)..last
        if (inside.none { luma[it] >= SHARP_LUMA }) return null
        val thick = maxOf(first, end)
        val even = thick.toFloat() / count <= maxEdge && (thick - thin).toFloat() / count <= MAX_UNEVEN
        return ((if (even) thick else thin) + 1f) / count
    }

    /**
     * The rows of a still image [height] rows tall that hold its picture, from its rows' brightness top to bottom.
     * Each dark edge is measured on its own, as a thumbnail's baked-in bars are often uneven, and one sample row more
     * goes with it, since the row where bar and picture blend still reads as picture. An edge darker than
     * [MAX_EDGE] of the image is the picture's own dark part and stays.
     */
    fun pictureRows(
        rowLuma: IntArray,
        height: Int,
    ): IntRange {
        if (tooDark(rowLuma)) return 0 until height
        val rows = rowLuma.size

        fun cut(edge: (Int) -> Int): Int {
            val dark = edge(BAR_LUMA).takeIf { it.toFloat() / rows >= MIN_EDGE } ?: edge(BLACK_LUMA)
            return if (dark.toFloat() / rows !in MIN_BLACK_EDGE..MAX_EDGE) 0 else ceil(height * (dark + 1f) / rows).toInt()
        }
        val top = cut { limit -> rowLuma.indexOfFirst { it > limit } }
        val bottom = cut { limit -> rows - 1 - rowLuma.indexOfLast { it > limit } }
        return top until height - bottom
    }

    /**
     * How much further than a zoom to cover a [boxWidth] x [boxHeight] box a [videoWidth] x [videoHeight] frame must
     * go so that its picture without the [bars] covers it, capped at [MAX_ZOOM].
     */
    fun extraScale(
        boxWidth: Float,
        boxHeight: Float,
        videoWidth: Float,
        videoHeight: Float,
        bars: FrameBars,
    ): Float {
        if (bars == FrameBars.NONE || boxWidth <= 0f || boxHeight <= 0f || videoWidth <= 0f || videoHeight <= 0f) return 1f
        val cover = maxOf(boxWidth / videoWidth, boxHeight / videoHeight)
        val trimmed =
            maxOf(boxWidth / (videoWidth * (1f - 2f * bars.columns)), boxHeight / (videoHeight * (1f - 2f * bars.rows)))
        return (trimmed / cover).coerceIn(1f, MAX_ZOOM)
    }

    /** Each row's brightness in [image], top to bottom, as [rowLevel] reads it. */
    fun rowLevels(image: Bitmap): IntArray {
        val pixels = pixelsOf(image)
        return IntArray(image.height) { y -> rowLevel(IntArray(image.width) { x -> luma(pixels[y * image.width + x]) }) }
    }

    /** Each column's brightness in [image], left to right. */
    fun columnLevels(image: Bitmap): IntArray {
        val pixels = pixelsOf(image)
        return IntArray(image.width) { x -> rowLevel(IntArray(image.height) { y -> luma(pixels[y * image.width + x]) }) }
    }

    private fun pixelsOf(image: Bitmap): IntArray =
        IntArray(image.width * image.height).also { image.getPixels(it, 0, image.width, 0, 0, image.width, image.height) }

    /**
     * A row's brightness as the level a quarter of it passes, not its brightest pixel: a logo can reach into a bar,
     * and a bright highlight next to one bleeds into it when the frame is scaled down, and either would make bar rows
     * read as picture.
     */
    fun rowLevel(luma: IntArray): Int = luma.sorted()[luma.size * 3 / 4]

    /** Whether the frame's [pixels] are all as dark as a fade from black, so they say nothing about the picture. */
    fun isDark(pixels: IntArray): Boolean = pixels.none { luma(it) >= CONTENT_LUMA }

    fun luma(pixel: Int): Int {
        val red = (pixel shr 16) and 0xFF
        val green = (pixel shr 8) and 0xFF
        val blue = pixel and 0xFF
        return (red * 299 + green * 587 + blue * 114) / 1000
    }
}

/**
 * Measures a music video's bars on [SAMPLES_PER_CLIP] frames of each clip, keeping only what all of them agree on,
 * so no clip loses picture that another one shows.
 */
@Stable
internal class LetterboxProbe {
    var view: PlayerView? = null
    var bars by mutableStateOf(FrameBars.NONE)
        private set
    private var agreed: FrameBars? = null
    private val sampled = HashMap<Int, Int>()

    /** Measures [clip] on the frame on show; false while it needs another, such as after a fade from black. */
    fun sample(clip: Int): Boolean {
        val taken = sampled[clip] ?: 0
        if (taken >= SAMPLES_PER_CLIP) return true
        val texture = view?.videoSurfaceView as? TextureView ?: return true
        if (!texture.isAvailable) return false
        val rows =
            texture
                .levels(LetterboxTrim.SAMPLE_ACROSS, LetterboxTrim.SAMPLE_LENGTH, LetterboxTrim::rowLevels)
                ?.let(LetterboxTrim::barFraction) ?: return false
        val columns =
            texture
                .levels(LetterboxTrim.SAMPLE_LENGTH, LetterboxTrim.SAMPLE_ACROSS, LetterboxTrim::columnLevels)
                ?.let(LetterboxTrim::sideFraction) ?: return false
        val found = FrameBars(rows, columns)
        agreed = agreed?.common(found) ?: found
        sampled[clip] = taken + 1
        if (taken + 1 < SAMPLES_PER_CLIP) return false
        bars = agreed ?: FrameBars.NONE
        return true
    }

    private fun TextureView.levels(
        width: Int,
        height: Int,
        read: (Bitmap) -> IntArray,
    ): IntArray? {
        val frame = getBitmap(width, height) ?: return null
        return read(frame).also { frame.recycle() }
    }

    private companion object {
        const val SAMPLES_PER_CLIP = 2
    }
}
