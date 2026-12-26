package io.github.aedev.flow.ui.components.musicplayer.lyrics

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** How far a held word's letters rise above their lift as they swell, how far they spread apart and how much they grow, in em. */
private const val RISE_EM = 0.035f
private const val SPREAD_EM = 0.05f
private const val SWELL = 0.1f

/** How many steps the spring table holds; a frame reads between two of them. */
private const val TABLE_STEPS = 60

/**
 * Apple Music's held word: a short word held a second or more lifts letter by letter, each a little after
 * the one before, swells as it rises, its letters spread from the middle and it glows, then it settles.
 * The springs are worked out once per word into a table; a frame only reads it.
 */
internal class HeldWordEmphasis(
    val letterDelayMs: Float,
    val spanMs: Float,
    /** How strongly the word swells and spreads: nothing at one second, all of it from two. */
    val strength: Float,
    /** How strongly the word glows, as a share of the user's glow: all of it from a second and a half. */
    val glowShare: Float,
    private val table: FloatArray,
) {
    /** How far through its emphasis letter [letter] is at [clockMs]. */
    fun fraction(
        clockMs: Long,
        wordStartMs: Long,
        letter: Int,
    ): Float = (clockMs - wordStartMs - (letter + 1) * letterDelayMs) / spanMs

    /** When every one of [letters] letters has settled. */
    fun endMs(
        wordStartMs: Long,
        letters: Int,
    ): Float = wordStartMs + letters * letterDelayMs + spanMs

    /** The letter's lift, as a share of the style's peak: it rises on a spring and stays up. */
    fun lift(fraction: Float): Float = sample(fraction, 0, 1f)

    /** The letter's swell: it rises with the lift and falls away once the word has been held. */
    fun pulse(fraction: Float): Float = sample(fraction, 1, 0f) * strength

    private fun sample(
        fraction: Float,
        offset: Int,
        settled: Float,
    ): Float {
        if (fraction <= 0f) return 0f
        if (fraction >= 1f) return settled
        val position = fraction * TABLE_STEPS
        val step = position.toInt().coerceAtMost(TABLE_STEPS - 1)
        val a = table[step * 2 + offset]
        val b = table[(step + 1) * 2 + offset]
        return a + (b - a) * (position - step)
    }
}

/** The emphasis of a word held for [wordMs] and written in [letters] letters. */
internal fun heldWordEmphasis(
    wordMs: Long,
    letters: Int,
): HeldWordEmphasis {
    val seconds = max(0.001f, wordMs / 1000f)
    val count = letters.coerceAtLeast(1)
    val delaySec = min(seconds / count * 0.4f, 0.4f)
    val holdSec = 2f * seconds / count
    val responseSec = min(3f, seconds)
    val spanSec = holdSec + responseSec * 2f
    val table = FloatArray((TABLE_STEPS + 1) * 2)
    for (step in 0..TABLE_STEPS) {
        val t = spanSec * step / TABLE_STEPS
        val rise = emphasisSpring(t, responseSec)
        table[step * 2] = if (step == TABLE_STEPS) 1f else rise
        table[step * 2 + 1] = if (step == TABLE_STEPS) 0f else rise * (1f - emphasisSpring(t - holdSec, responseSec))
    }
    return HeldWordEmphasis(
        letterDelayMs = delaySec * 1000f,
        spanMs = spanSec * 1000f,
        strength = (seconds - 1f).coerceIn(0f, 1f),
        glowShare = ((seconds - 1f) / 0.5f).coerceIn(0f, 1f),
        table = table,
    )
}

/** A critically damped spring's step response [tSec] in, settling in about [responseSec]. */
internal fun emphasisSpring(
    tSec: Float,
    responseSec: Float,
): Float {
    if (tSec <= 0f) return 0f
    val i = 2f * PI.toFloat() * tSec / max(0.001f, responseSec)
    return 1f - (1f + i) * exp(-i)
}

/** How bright a held word's glow is at [fraction] of its emphasis: it flares early and fades slowly. */
internal fun heldWordGlow(fraction: Float): Float =
    when {
        fraction <= 0f || fraction >= 1f -> 0f
        fraction < 0.15f -> 0.8f * fraction / 0.15f
        fraction < 0.3f -> 0.8f + 0.2f * (fraction - 0.15f) / 0.15f
        fraction < 0.6f -> 1f - 0.7f * (fraction - 0.3f) / 0.3f
        else -> 0.3f * (1f - fraction) / 0.4f
    }

/** Where letter [letter] of [letters] spreads to as the word swells: -1 at the first, 1 at the last. */
internal fun letterSpread(
    letter: Int,
    letters: Int,
): Float {
    val half = max(1f, (letters - 1) / 2f)
    return (letter - (letters - 1) / 2f) / half
}

/** Which prepared glow strength the word shows at [clockMs], or -1 for none. */
internal fun HeldWordEmphasis.glowLevel(
    clockMs: Long,
    wordStartMs: Long,
): Int {
    if (clockMs == Long.MIN_VALUE) return -1
    val share = glowShare * heldWordGlow(fraction(clockMs, wordStartMs, 0))
    return ((share * GLOW_LEVELS).toInt() - 1).coerceAtMost(GLOW_LEVELS - 1)
}

/** How a held word's letter is placed this frame: its lift and swell, in px, its spread and its size. */
internal class HeldLetterPose {
    var liftPx = 0f
    var dxPx = 0f
    var scale = 1f
}

/** Fills [pose] for letter [letter] of [letters], scaled by the line's [lineLift] so a line letting go settles it. */
internal fun HeldWordEmphasis.pose(
    pose: HeldLetterPose,
    clockMs: Long,
    wordStartMs: Long,
    letter: Int,
    letters: Int,
    peakPx: Float,
    fontPx: Float,
    lineLift: Float,
) {
    val fraction = fraction(clockMs, wordStartMs, letter)
    val pulse = pulse(fraction) * lineLift
    pose.liftPx = lift(fraction) * peakPx * lineLift + RISE_EM * fontPx * pulse
    pose.dxPx = letterSpread(letter, letters) * SPREAD_EM * fontPx * pulse
    pose.scale = 1f + SWELL * pulse
}
