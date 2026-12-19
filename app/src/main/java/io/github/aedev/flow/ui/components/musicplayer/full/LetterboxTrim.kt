package io.github.aedev.flow.ui.components.musicplayer.full

import android.view.TextureView
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.media3.ui.PlayerView

/**
 * Black bars baked into a music video's frames, such as a film's letterbox, which Fill would otherwise show as
 * dark bands. They are measured on a small copy of a clip's first frame, not watched frame by frame.
 */
internal object LetterboxTrim {
    const val SAMPLE_WIDTH = 32
    const val SAMPLE_HEIGHT = 48

    /** The brightest a row can be and still count as part of a bar. */
    private const val BAR_LUMA = 28

    /** A frame with nothing brighter than this is a dark scene, which can't tell bars from picture. */
    private const val CONTENT_LUMA = 56

    /** Bars thinner than this are left alone. */
    private const val MIN_BAR = 0.04f

    /** Never zoom in further than this to hide bars. */
    const val MAX_ZOOM = 1.6f

    /**
     * The share of the frame's height each bar takes, from the brightest pixel of each of its rows, top to bottom:
     * the thinner of the two dark edges, as a letterbox is even. 0 for none, null when the frame is too dark to say.
     */
    fun barFraction(rowLuma: IntArray): Float? {
        if (rowLuma.isEmpty() || rowLuma.max() < CONTENT_LUMA) return null
        val top = rowLuma.indexOfFirst { it > BAR_LUMA }
        val bottom = rowLuma.size - 1 - rowLuma.indexOfLast { it > BAR_LUMA }
        val bar = minOf(top, bottom).toFloat() / rowLuma.size
        return if (bar < MIN_BAR) 0f else bar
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

    fun sample(clip: Int) {
        val texture = view?.videoSurfaceView as? TextureView ?: return
        if (!texture.isAvailable || clip in sampled) return
        val frame = texture.getBitmap(LetterboxTrim.SAMPLE_WIDTH, LetterboxTrim.SAMPLE_HEIGHT) ?: return
        val rows = IntArray(frame.height) { y -> (0 until frame.width).maxOf { x -> LetterboxTrim.luma(frame.getPixel(x, y)) } }
        frame.recycle()
        sampled += clip
        val found = LetterboxTrim.barFraction(rows) ?: return
        bar = if (measured) minOf(bar, found) else found
        measured = true
    }
}
