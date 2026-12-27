package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawTransform
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.drawText
import io.github.aedev.flow.data.lyrics.WordTimestamp
import kotlin.math.max

/** The curves Braccato's letters move on: an even rise to the crest, then a long ease down. */
internal val BraccatoEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
internal val BraccatoRise = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
internal val BraccatoFall = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/** A word held longer than this pops its letters and glows. */
internal const val BRACCATO_LONG_WORD_MS = 1_500L

private const val WOBBLE_MS = 1_000f
private const val WOBBLE_PEAK = 0.125f
private const val WOBBLE_SETTLE = 0.75f
private const val WOBBLE_SHIFT_EM = 0.05f
private const val WOBBLE_STRETCH = 0.025f

/** A run of syllables longer than this, sung as one word, does not wobble: it would sway too far. */
private const val WOBBLE_MAX_CHARS = 20

private const val GLOW_MIN_MS = 1_200f
private const val GLOW_LENGTH_SHARE = 1.2f

/** The shrinking glow is drawn from this many fixed blur radii, blended in pairs, so it never visibly steps. */
internal const val GLOW_RADII = 6
internal const val GLOW_ALPHAS = 16

/**
 * How much bigger a letter of a long word stands at [phase] of its wave (see [ripplePhase]): it swells to
 * the motion's pop at the crest and shrinks back as it settles. Short words keep their size.
 */
internal fun letterPopScale(
    phase: Float,
    wordMs: Long,
    motion: LyricsMotion,
): Float {
    if (motion.letterPop == 0f || wordMs <= motion.letterPopMinMs || phase <= 0f || phase >= 1f) return 1f
    val crest = motion.crest
    val share =
        if (phase < crest) {
            motion.riseEasing.transform(phase / crest)
        } else {
            1f - motion.fallEasing.transform((phase - crest) / (1f - crest))
        }
    return 1f + motion.letterPop * share
}

/** A word's sideways nudge, in em, and its stretch [elapsedMs] after it starts: out quickly, back by three quarters of a second. */
internal fun wobbleShiftEm(elapsedMs: Float): Float = WOBBLE_SHIFT_EM * wobbleShare(elapsedMs)

internal fun wobbleStretch(elapsedMs: Float): Float = 1f + WOBBLE_STRETCH * wobbleShare(elapsedMs)

private fun wobbleShare(elapsedMs: Float): Float {
    if (elapsedMs <= 0f || elapsedMs >= WOBBLE_MS) return 0f
    val p = BraccatoEase.transform(elapsedMs / WOBBLE_MS)
    return when {
        p < WOBBLE_PEAK -> p / WOBBLE_PEAK
        p < WOBBLE_SETTLE -> 1f - BraccatoRise.transform((p - WOBBLE_PEAK) / (WOBBLE_SETTLE - WOBBLE_PEAK))
        else -> 0f
    }
}

/**
 * How large a long word's glow is [elapsedMs] after the word starts, as a share of its widest: it is
 * widest as the word starts and shrinks away over a little longer than the word. -1 when it has none.
 */
internal fun shrinkingGlowShare(
    elapsedMs: Float,
    wordMs: Long,
): Float {
    if (wordMs <= BRACCATO_LONG_WORD_MS) return -1f
    val length = max(wordMs * GLOW_LENGTH_SHARE, GLOW_MIN_MS)
    if (elapsedMs < 0f || elapsedMs >= length) return -1f
    return (1f - BraccatoEase.transform(elapsedMs / length)).coerceAtLeast(0f)
}

/**
 * When the effects of a line's words have all played out: letter waves after the last word, the glow
 * of a long word and the wobble of the last word. A line letting go keeps them running until then.
 */
internal fun braccatoEffectsEndMs(
    words: List<WordTimestamp>,
    motion: LyricsMotion,
): Long =
    words.maxOfOrNull { word ->
        val wordMs = word.endTime - word.startTime
        val glowEnd = if (wordMs > BRACCATO_LONG_WORD_MS) word.startTime + max(wordMs * GLOW_LENGTH_SHARE, GLOW_MIN_MS).toLong() else 0L
        maxOf(word.endTime + motion.rippleMinMs.toLong(), glowEnd, word.startTime + WOBBLE_MS.toLong())
    } ?: 0L

/** How long a line letting go keeps its effects running past [lastSungMs], at most the motion's tail. */
internal fun effectsTailMs(
    words: List<WordTimestamp>,
    lastSungMs: Long,
    motion: LyricsMotion,
): Int {
    if (motion.effectsTailMs == 0 || lastSungMs == Long.MIN_VALUE) return 0
    return (braccatoEffectsEndMs(words, motion) - lastSungMs - motion.exitMs).coerceIn(0L, motion.effectsTailMs.toLong()).toInt()
}

/**
 * Words written together with no space between them, as syllables of one word are, wobble as one from
 * the first one's start, about the middle of their ink on each row. Runs longer than 20 characters don't.
 */
internal fun markWobbleGroups(
    texts: List<String>,
    ranges: List<IntRange>,
    words: List<KaraokeWord>,
    cells: List<KaraokeCell>,
) {
    var start = 0
    while (start < words.size) {
        var end = start
        while (end + 1 < words.size && ranges[end + 1].first == ranges[end].last + 1) end++
        val chars = (start..end).sumOf { texts[it].length }
        if (chars <= WOBBLE_MAX_CHARS) {
            for (k in start..end) words[k].wobbleStartMs = words[start].startMs
            cells
                .filter { it.word in start..end }
                .groupBy { it.row }
                .values
                .forEach { row ->
                    val centre = (row.minOf { it.inkLeft } + row.maxOf { it.inkRight }) / 2f
                    row.forEach { it.groupCx = centre }
                }
        }
        start = end + 1
    }
}

/** Nudges and stretches a word as its wobble runs, about [pivotX]; a line letting go settles it with its lift. */
internal fun DrawTransform.wobble(
    word: KaraokeWord?,
    pivotX: Float,
    frame: CadenceFrame,
) {
    if (!frame.motion.wobble || word == null || word.wobbleStartMs == Long.MIN_VALUE || frame.liftClock == Long.MIN_VALUE) return
    val elapsed = (frame.liftClock - word.wobbleStartMs).toFloat()
    val stretch = 1f + (wobbleStretch(elapsed) - 1f) * frame.lineLift
    if (stretch == 1f) return
    translate(left = wobbleShiftEm(elapsed) * frame.fontPx * frame.lineLift)
    scale(stretch, 1f, Offset(pivotX, 0f))
}

/** The prepared glows, [GLOW_RADII] radii by [GLOW_ALPHAS] strengths, made once per colour. */
internal fun shrinkingGlows(
    color: Color,
    widestPx: Float,
    peakAlpha: Float,
): Array<Shadow> =
    Array(GLOW_RADII * GLOW_ALPHAS) { i ->
        val radius = widestPx * (i / GLOW_ALPHAS + 1) / GLOW_RADII
        Shadow(color = color.copy(alpha = peakAlpha * (i % GLOW_ALPHAS + 1) / GLOW_ALPHAS), blurRadius = radius)
    }

/**
 * A long word's shrinking glow: the two prepared radii either side of this frame's size, each at its
 * share of [strength], so the size moves smoothly without a new blur per frame.
 */
internal fun DrawScope.drawShrinkingGlow(
    geometry: KaraokeGeometry,
    index: Int,
    frame: CadenceFrame,
    glows: Array<Shadow>,
    strength: Float,
    liftPx: Float,
) {
    val cell = geometry.cells[index]
    val glowLayout = cell.glow ?: return
    val word = geometry.words.getOrNull(cell.word) ?: return
    if (frame.liftClock == Long.MIN_VALUE || strength <= 0f) return
    val share = shrinkingGlowShare((frame.liftClock - word.startMs).toFloat(), word.endMs - word.startMs)
    if (share <= 0f) return
    val size = share * GLOW_RADII
    val lower = size.toInt()
    val blend = size - lower
    val row = geometry.rows[cell.row]
    val grow = geometry.cellScale[index]
    withTransform({
        wobble(word, cell.groupCx + geometry.cellDx[index], frame)
        translate(geometry.cellDx[index], row.dy)
        if (grow != 1f) scale(grow, grow, Offset((cell.inkLeft + cell.inkRight) / 2f, row.layout.firstBaseline))
    }) {
        translate(
            left = cell.inkLeft - glowLayout.getBoundingBox(0).left,
            top = row.layout.firstBaseline - glowLayout.firstBaseline - liftPx,
        ) {
            glowAt(glows, lower - 1, strength * (1f - blend))?.let { drawText(glowLayout, color = Color.Transparent, shadow = it) }
            glowAt(glows, lower, strength * blend)?.let { drawText(glowLayout, color = Color.Transparent, shadow = it) }
        }
    }
}

private fun glowAt(
    glows: Array<Shadow>,
    radius: Int,
    strength: Float,
): Shadow? {
    if (radius !in 0 until GLOW_RADII) return null
    val level = (strength * GLOW_ALPHAS).toInt().coerceAtMost(GLOW_ALPHAS) - 1
    return if (level < 0) null else glows[radius * GLOW_ALPHAS + level]
}
