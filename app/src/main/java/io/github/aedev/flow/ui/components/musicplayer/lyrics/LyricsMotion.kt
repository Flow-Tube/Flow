package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import io.github.aedev.flow.data.local.LyricsAnimationStyle
import java.text.BreakIterator

/** Which words of a line rise letter by letter: all of them, or only Apple Music's short held words. */
internal enum class LetterSplit {
    ALL,
    EMPHASIS,
}

/**
 * How a style drawn letter by letter ([drawCadenceLine]) moves: how high letters rise ([peakEm] of the font
 * size), when they crest and how much of the crest they keep ([crest], [settle]), how long the wave takes, how
 * held notes swell, whether hyphenated runs climb, how far the fill front trails the timing ([fillLag], a share
 * of the word) and how long the line takes to let go once the next one starts. Letters rise on [riseEasing]
 * and settle on [fallEasing]; letters of words held past [letterPopMinMs] grow by [letterPop] at their crest;
 * [wobble] nudges each word as it starts, [shrinkingGlow] gives long words a glow that shrinks away, and
 * a line letting go keeps these running for up to [effectsTailMs]. With [heldWordEmphasis], the words split
 * letter by letter move as a [HeldWordEmphasis] instead of on the wave. With [followsVoice] nothing moves
 * before its word is sung, words start unlit and end lit, and held notes rise higher and stay up.
 */
internal class LyricsMotion(
    val letters: LetterSplit,
    val peakEm: Float,
    val crest: Float,
    val settle: Float,
    val rippleMinMs: Float,
    val rippleMaxMs: Float,
    val swellPeak: Float,
    val swellMinMs: Float,
    val swellFullMs: Float,
    val crescendo: Boolean,
    val fillLag: Float,
    val exitMs: Int,
    val exitFillMs: Float,
    val swellSplitWordsOnly: Boolean = false,
    val riseEasing: Easing = FastOutSlowInEasing,
    val fallEasing: Easing = LinearOutSlowInEasing,
    val letterPop: Float = 0f,
    val letterPopMinMs: Long = 0L,
    val wobble: Boolean = false,
    val shrinkingGlow: Boolean = false,
    val effectsTailMs: Int = 0,
    val heldWordEmphasis: Boolean = false,
    val followsVoice: Boolean = false,
)

/** Flow's own: letters rise as the front reaches them, held notes grow and stay up, sung-apart runs climb. */
internal val CadenceMotion =
    LyricsMotion(
        letters = LetterSplit.ALL,
        peakEm = CADENCE_PEAK_EM,
        crest = 0.4f,
        settle = 0.4f,
        rippleMinMs = 420f,
        rippleMaxMs = 900f,
        swellPeak = 0.035f,
        swellMinMs = 900f,
        swellFullMs = 1_800f,
        crescendo = true,
        fillLag = 0f,
        exitMs = CADENCE_EXIT_MS,
        exitFillMs = 180f,
        followsVoice = true,
    )

/**
 * In the manner of Apple Music: each word rises a little as the soft front lights it and stays up, and a short
 * word held for a second or more lifts letter by letter, its letters swelling and spreading while the words
 * around it stay where they are.
 */
internal val AppleMusicMotion =
    LyricsMotion(
        letters = LetterSplit.EMPHASIS,
        peakEm = 0.06f,
        crest = 0.5f,
        settle = 1f,
        rippleMinMs = 500f,
        rippleMaxMs = 1_100f,
        swellPeak = 0f,
        swellMinMs = EMPHASIS_MIN_MS.toFloat(),
        swellFullMs = 1_600f,
        crescendo = false,
        fillLag = 0f,
        exitMs = 600,
        exitFillMs = 180f,
        swellSplitWordsOnly = true,
        heldWordEmphasis = true,
    )

/**
 * In the manner of BetterLyrics' Braccato: every letter rides a long, eased wave just ahead of a trailing
 * front and settles slightly raised; letters of words held past a second and a half pop as they crest and
 * the word glows, shrinking away; each word sways a little as it starts.
 */
internal val BraccatoMotion =
    LyricsMotion(
        letters = LetterSplit.ALL,
        peakEm = 0.05f,
        crest = 0.4f,
        settle = 0.4f,
        rippleMinMs = 900f,
        rippleMaxMs = 2_400f,
        swellPeak = 0f,
        swellMinMs = 1_500f,
        swellFullMs = 2_400f,
        crescendo = false,
        fillLag = 0.2f,
        exitMs = 500,
        exitFillMs = 180f,
        riseEasing = BraccatoRise,
        fallEasing = BraccatoFall,
        letterPop = 0.11f,
        letterPopMinMs = BRACCATO_LONG_WORD_MS,
        wobble = true,
        shrinkingGlow = true,
        effectsTailMs = 1_000,
    )

/** The letter-by-letter motion [style] draws with, or null for the styles drawn another way. */
internal fun lyricsMotion(style: LyricsAnimationStyle): LyricsMotion? =
    when (style) {
        LyricsAnimationStyle.CADENCE -> CadenceMotion
        LyricsAnimationStyle.APPLE_MUSIC -> AppleMusicMotion
        LyricsAnimationStyle.BRACCATO -> BraccatoMotion
        else -> null
    }

/** Apple Music's emphasis: a word of at most seven letters held for a second or more. */
internal fun isEmphasisWord(
    text: String,
    durationMs: Long,
): Boolean = durationMs >= EMPHASIS_MIN_MS && graphemeCount(text.trim()) in 1..EMPHASIS_MAX_LETTERS

private fun graphemeCount(text: String): Int {
    val breaks = BreakIterator.getCharacterInstance().apply { setText(text) }
    var count = 0
    while (breaks.next() != BreakIterator.DONE) count++
    return count
}

private const val EMPHASIS_MIN_MS = 1_000L
private const val EMPHASIS_MAX_LETTERS = 7
