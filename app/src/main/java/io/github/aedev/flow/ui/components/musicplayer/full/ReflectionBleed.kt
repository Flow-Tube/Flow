package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Immutable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** How the Reflection look's mirror is drawn: a [tint] settles it into a dark shade of the cover, off with the Shade switch, and a [blur] grows down it. */
@Immutable
internal data class ReflectionStyle(
    val tint: Boolean = true,
    val blur: Boolean = true,
)

/**
 * The Reflection look's mirror as one still image (#2439). It starts [LEAD] of the cover above the cover's bottom
 * edge, fading in over the sharp cover, and continues below it as the cover's bottom flipped and slowly receding, under
 * a blur that grows from nothing with the distance and a tone that settles into a dark shade of the cover. The blur
 * already runs where the cover ends, so there is no line between the cover and its mirror, and the mirror has no end.
 * Pixels are ARGB, row by row; everything here runs once per cover, off the main thread.
 */
internal object ReflectionBleed {
    /** The share of the cover above its bottom edge where the blur begins: just enough to hide the seam, as anything more veils the art (#2439). */
    const val LEAD = 0.04f

    /** Cover rows reflected per mirror row: the mirror recedes slowly, so only the cover's bottom shows in it. */
    const val RECEDE = 0.4f

    /** The rows over which the image fades in on top of the sharp cover, as a share of the width. */
    private const val FADE_IN = 0.04f

    /** The blur reaches its strongest this many widths below where it begins, on a curve steep at the start. */
    private const val BLUR_SPAN = 0.62f
    private const val BLUR_CURVE = 1.8f

    /** Box radii as a share of the width; each row blends the two nearest, so the blur grows smoothly. */
    private val LEVELS = floatArrayOf(0f, 0.002f, 0.004f, 0.007f, 0.011f, 0.017f, 0.025f, 0.036f, 0.05f, 0.068f, 0.09f, 0.115f)

    /** The tone takes over from the cover's bottom edge down over this many widths, up to [TONE_STRENGTH]. */
    private const val TONE_SPAN = 0.9f
    private const val TONE_STRENGTH = 0.88f
    private const val TONE_DESATURATE = 0.4f
    private const val TONE_MIN_LUMA = 0.08f
    private const val TONE_MAX_LUMA = 0.28f

    /** The cover's bottom share that sets the tone. */
    private const val TONE_SOURCE = 0.2f

    private const val BOX_PASSES = 3

    fun leadRows(coverHeight: Int): Int = (coverHeight * LEAD).roundToInt()

    /**
     * [cover] is [width] x [coverHeight]; the result is [width] x ([leadRows] + [belowRows]), placed with its top
     * [leadRows] above the cover's bottom edge. Without [fadeIn] it starts opaque, for a mirror kept under a layer
     * that does the fading itself.
     */
    fun render(
        cover: IntArray,
        width: Int,
        coverHeight: Int,
        belowRows: Int,
        fadeIn: Boolean = true,
        style: ReflectionStyle = ReflectionStyle(),
    ): IntArray {
        val lead = leadRows(coverHeight)
        val rows = lead + belowRows
        val canvas = mirrored(cover, width, coverHeight, lead, belowRows)
        val tone = tone(cover, width, coverHeight)
        val radii = FloatArray(rows) { if (style.blur) blurRadius(it, width) else 0f }
        val levelRadii = FloatArray(LEVELS.size) { LEVELS[it] * width }
        val upper = IntArray(rows) { row -> levelRadii.indexOfFirst { it >= radii[row] }.let { if (it < 0) LEVELS.lastIndex else it } }
        val lower = IntArray(rows) { max(upper[it] - 1, 0) }
        val levels =
            Array(LEVELS.size) { level ->
                val used = (0 until rows).filter { lower[it] == level || upper[it] == level }
                if (used.isEmpty()) null else BlurredRows(canvas, width, rows, used.first(), used.last(), levelRadii[level])
            }
        val fadeRows = max(1, (width * FADE_IN).roundToInt())
        val out = IntArray(width * rows)
        for (row in 0 until rows) {
            val low = lower[row]
            val high = upper[row]
            val span = levelRadii[high] - levelRadii[low]
            val mix = if (span <= 0f) 0f else ((radii[row] - levelRadii[low]) / span).coerceIn(0f, 1f)
            val toneMix = if (style.tint) toneShare((row - lead) / width.toFloat()) else 0f
            val alpha = if (fadeIn) (smootherstep((row + 0.5f) / fadeRows) * 255).roundToInt() else 255
            val lowRow = levels[low]!!
            val highRow = levels[high]!!
            for (x in 0 until width) {
                val a = lowRow.pixel(x, row)
                val b = highRow.pixel(x, row)
                val dither = dither(x, row)
                out[row * width + x] =
                    (alpha shl 24) or
                    (channel(a shr 16, b shr 16, mix, tone shr 16, toneMix, dither) shl 16) or
                    (channel(a shr 8, b shr 8, mix, tone shr 8, toneMix, dither) shl 8) or
                    channel(a, b, mix, tone, toneMix, dither)
            }
        }
        return out
    }

    /** How much the tone has taken over [widths] widths of the cover below its edge. */
    fun toneShare(widths: Float): Float = TONE_STRENGTH * smootherstep(widths / TONE_SPAN)

    /** The blur radius in pixels at [row]: none where the image begins, growing on a curve to the largest level. */
    fun blurRadius(
        row: Int,
        width: Int,
    ): Float = LEVELS.last() * width * (row / (BLUR_SPAN * width)).coerceIn(0f, 1f).pow(BLUR_CURVE)

    /** A dark, calm shade of the cover's bottom, so the controls on it stay readable whatever the cover. */
    fun tone(
        cover: IntArray,
        width: Int,
        coverHeight: Int,
    ): Int {
        val first = (coverHeight * (1f - TONE_SOURCE)).toInt().coerceIn(0, coverHeight - 1)
        var red = 0L
        var green = 0L
        var blue = 0L
        val count = (coverHeight - first).toLong() * width
        for (i in first * width until coverHeight * width) {
            val p = cover[i]
            red += (p shr 16) and 0xFF
            green += (p shr 8) and 0xFF
            blue += p and 0xFF
        }
        var r = red / count.toFloat()
        var g = green / count.toFloat()
        var b = blue / count.toFloat()
        val gray = luma(r, g, b)
        r += (gray - r) * TONE_DESATURATE
        g += (gray - g) * TONE_DESATURATE
        b += (gray - b) * TONE_DESATURATE
        val luma = max(luma(r, g, b), 1f)
        val scale = (luma.coerceIn(TONE_MIN_LUMA * 255, TONE_MAX_LUMA * 255)) / luma
        return (0xFF shl 24) or
            ((r * scale).roundToInt().coerceIn(0, 255) shl 16) or
            ((g * scale).roundToInt().coerceIn(0, 255) shl 8) or
            (b * scale).roundToInt().coerceIn(0, 255)
    }

    /** The cover's last [lead] rows, then its bottom flipped and receding over [belowRows], so the seam is continuous. */
    private fun mirrored(
        cover: IntArray,
        width: Int,
        coverHeight: Int,
        lead: Int,
        belowRows: Int,
    ): IntArray {
        val canvas = IntArray(width * (lead + belowRows))
        cover.copyInto(canvas, 0, (coverHeight - lead) * width, coverHeight * width)
        for (y in 0 until belowRows) {
            val at = min(y * RECEDE, coverHeight - 1f)
            val near = at.toInt()
            val far = min(near + 1, coverHeight - 1)
            val t = at - near
            val nearRow = (coverHeight - 1 - near) * width
            val farRow = (coverHeight - 1 - far) * width
            val target = (lead + y) * width
            for (x in 0 until width) {
                canvas[target + x] = mixPixel(cover[nearRow + x], cover[farRow + x], t)
            }
        }
        return canvas
    }

    /** [canvas] blurred with a box of [radius] repeated [BOX_PASSES] times, kept only for rows [first]..[last]. */
    private class BlurredRows(
        canvas: IntArray,
        private val width: Int,
        rows: Int,
        private val first: Int,
        last: Int,
        radius: Float,
    ) {
        private val pixels: IntArray

        init {
            val half = radius / BOX_PASSES
            if (half <= 0f) {
                pixels = canvas.copyOfRange(first * width, (last + 1) * width)
            } else {
                val margin = (half * BOX_PASSES).toInt() + 2
                val top = max(0, first - margin)
                val bottom = min(rows - 1, last + margin)
                val height = bottom - top + 1
                var slice = canvas.copyOfRange(top * width, (bottom + 1) * width)
                val scratch = IntArray(slice.size)
                repeat(BOX_PASSES) {
                    boxPass(slice, scratch, lines = height, length = width, step = 1, lineStep = width, half = half)
                    boxPass(scratch, slice, lines = width, length = height, step = width, lineStep = 1, half = half)
                }
                pixels = slice.copyOfRange((first - top) * width, (last - top + 1) * width)
            }
        }

        fun pixel(
            x: Int,
            row: Int,
        ): Int = pixels[(row - first) * width + x]
    }

    /** smootherstep, 0 below 0 and 1 above 1. */
    fun smootherstep(value: Float): Float {
        val x = value.coerceIn(0f, 1f)
        return x * x * x * (x * (x * 6f - 15f) + 10f)
    }
}

/**
 * One running-sum box pass along [lines] lines of [length] pixels with edges held, from [source] into [target].
 * [half] may be fractional: the two outer samples are weighted by its fraction, so the blur grows continuously.
 */
private fun boxPass(
    source: IntArray,
    target: IntArray,
    lines: Int,
    length: Int,
    step: Int,
    lineStep: Int,
    half: Float,
) {
    val whole = half.toInt()
    val fraction = half - whole
    val norm = 1f / (2 * half + 1)
    for (line in 0 until lines) {
        val base = line * lineStep

        fun at(i: Int): Int = source[base + i.coerceIn(0, length - 1) * step]
        var red = 0f
        var green = 0f
        var blue = 0f
        for (i in -whole..whole) {
            val p = at(i)
            red += (p shr 16) and 0xFF
            green += (p shr 8) and 0xFF
            blue += p and 0xFF
        }
        for (i in 0 until length) {
            val outerBefore = at(i - whole - 1)
            val outerAfter = at(i + whole + 1)
            val r = red + fraction * (((outerBefore shr 16) and 0xFF) + ((outerAfter shr 16) and 0xFF))
            val g = green + fraction * (((outerBefore shr 8) and 0xFF) + ((outerAfter shr 8) and 0xFF))
            val b = blue + fraction * ((outerBefore and 0xFF) + (outerAfter and 0xFF))
            target[base + i * step] =
                (0xFF shl 24) or
                ((r * norm).roundToInt().coerceIn(0, 255) shl 16) or
                ((g * norm).roundToInt().coerceIn(0, 255) shl 8) or
                (b * norm).roundToInt().coerceIn(0, 255)
            val leaving = at(i - whole)
            val entering = at(i + whole + 1)
            red += ((entering shr 16) and 0xFF) - ((leaving shr 16) and 0xFF)
            green += ((entering shr 8) and 0xFF) - ((leaving shr 8) and 0xFF)
            blue += (entering and 0xFF) - (leaving and 0xFF)
        }
    }
}

private fun mixPixel(
    a: Int,
    b: Int,
    t: Float,
): Int {
    fun mix(shift: Int): Int {
        val from = (a shr shift) and 0xFF
        val to = (b shr shift) and 0xFF
        return (from + (to - from) * t).roundToInt()
    }
    return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
}

private fun channel(
    low: Int,
    high: Int,
    mix: Float,
    tone: Int,
    toneMix: Float,
    dither: Float,
): Int {
    val from = (low and 0xFF).toFloat()
    val blurred = from + ((high and 0xFF) - from) * mix
    val toned = blurred + ((tone and 0xFF) - blurred) * toneMix
    return (toned + dither).roundToInt().coerceIn(0, 255)
}

// A fixed half-step of noise per pixel, so the long, soft ramps show no bands on 8-bit screens.
private fun dither(
    x: Int,
    y: Int,
): Float {
    val hash = (x * 73_856_093) xor (y * 19_349_663)
    return ((hash ushr 8) and 0xFF) / 255f - 0.5f
}

private fun luma(
    r: Float,
    g: Float,
    b: Float,
): Float = 0.299f * r + 0.587f * g + 0.114f * b
