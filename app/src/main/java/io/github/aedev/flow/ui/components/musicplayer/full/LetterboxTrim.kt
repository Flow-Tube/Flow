package io.github.aedev.flow.ui.components.musicplayer.full

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.PlayerView
import kotlin.math.ceil

/**
 * Black bars baked into a music video's frames, such as a film's letterbox, which Fill would otherwise show as
 * dark bands. They are measured on a small copy of a clip's first frame, not watched frame by frame.
 */
internal object LetterboxTrim {
    const val SAMPLE_WIDTH = 32
    const val SAMPLE_HEIGHT = 96

    /** The brightest a row can be and still count as part of a bar. */
    private const val BAR_LUMA = 28

    /** A frame with nothing brighter than this is a dark scene, which can't tell bars from picture. */
    private const val CONTENT_LUMA = 56

    /** A dark edge thinner than this is left alone, and one wider is the picture's own dark part. */
    private const val MIN_EDGE = 0.02f
    private const val MAX_EDGE = 0.2f

    /** Never zoom in further than this to hide bars. */
    const val MAX_ZOOM = 1.6f

    /**
     * The share of the frame's height to zoom past at each edge, from its rows' brightness top to bottom, so both bars
     * go: the thicker one, as an encoded letterbox is often a little uneven, and one sample row more, since the row
     * where bar and picture blend still reads as picture. A frame needs both edges dark to have bars, and an edge wider
     * than [MAX_EDGE] is the picture's own dark part, so the thinner one is used then. 0 for none, null when the frame
     * is too dark to say.
     */
    fun barFraction(rowLuma: IntArray): Float? {
        if (rowLuma.isEmpty() || rowLuma.max() < CONTENT_LUMA) return null
        val rows = rowLuma.size
        val top = rowLuma.indexOfFirst { it > BAR_LUMA }
        val bottom = rows - 1 - rowLuma.indexOfLast { it > BAR_LUMA }
        val thin = minOf(top, bottom)
        if (thin.toFloat() / rows !in MIN_EDGE..MAX_EDGE) return 0f
        val thick = maxOf(top, bottom)
        return ((if (thick.toFloat() / rows <= MAX_EDGE) thick else thin) + 1f) / rows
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
        val whole = 0 until height
        if (rowLuma.isEmpty() || rowLuma.max() < CONTENT_LUMA) return whole
        val rows = rowLuma.size

        fun cut(dark: Int): Int {
            val share = dark.toFloat() / rows
            return if (share < MIN_EDGE || share > MAX_EDGE) 0 else ceil(height * (dark + 1f) / rows).toInt()
        }
        val top = cut(rowLuma.indexOfFirst { it > BAR_LUMA })
        val bottom = cut(rows - 1 - rowLuma.indexOfLast { it > BAR_LUMA })
        return top until height - bottom
    }

    /**
     * How much further than a zoom to cover a [boxWidth] x [boxHeight] box a [videoWidth] x [videoHeight] frame must
     * go so that its picture without the bars covers it, capped at [MAX_ZOOM].
     */
    fun extraScale(
        boxWidth: Float,
        boxHeight: Float,
        videoWidth: Float,
        videoHeight: Float,
        bar: Float,
    ): Float {
        if (bar <= 0f || boxWidth <= 0f || boxHeight <= 0f || videoWidth <= 0f || videoHeight <= 0f) return 1f
        val cover = maxOf(boxWidth / videoWidth, boxHeight / videoHeight)
        val trimmed = maxOf(boxWidth / videoWidth, boxHeight / (videoHeight * (1f - 2f * bar)))
        return (trimmed / cover).coerceIn(1f, MAX_ZOOM)
    }

    /** Each row's brightness in [image], top to bottom, as [rowLevel] reads it. */
    fun rowLevels(image: Bitmap): IntArray =
        IntArray(image.height) { y -> rowLevel(IntArray(image.width) { x -> luma(image.getPixel(x, y)) }) }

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
 * Measures a music video's bars once on each clip's first frame, keeping the thinnest it found, so no clip loses
 * picture that another one shows.
 */
@Stable
internal class LetterboxProbe {
    var view: PlayerView? = null
    var bar by mutableFloatStateOf(0f)
        private set
    private var measured = false
    private val sampled = HashSet<Int>()

    /** Measures [clip] on the frame on show; false when that frame can't tell yet, such as a fade from black. */
    fun sample(clip: Int): Boolean {
        if (clip in sampled) return true
        val texture = view?.videoSurfaceView as? TextureView ?: return true
        if (!texture.isAvailable) return false
        val frame = texture.getBitmap(LetterboxTrim.SAMPLE_WIDTH, LetterboxTrim.SAMPLE_HEIGHT) ?: return false
        val rows = LetterboxTrim.rowLevels(frame)
        frame.recycle()
        val found = LetterboxTrim.barFraction(rows) ?: return false
        sampled += clip
        bar = if (measured) minOf(bar, found) else found
        measured = true
        return true
    }
}
