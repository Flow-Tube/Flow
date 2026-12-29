package io.github.aedev.flow.ui.components.musicplayer.lyrics

import io.github.aedev.flow.data.local.LyricsAnimationStyle
import io.github.aedev.flow.data.lyrics.LyricsEntry
import kotlin.math.abs
import kotlin.math.roundToLong

/** How bright the lines that are not sung stay, in the styles with smooth line transitions. */
internal const val SMOOTH_UNLIT_ALPHA = 0.35f

/*
 * No Material motion token runs this long: the slowest effects token is about 0.17 s. These follow
 * Apple Music's slow dimming and shrinking of the lines around the sung one, which is what the two
 * styles that use them are modelled on.
 */
internal const val LINE_FADE_MS = 750
internal const val LINE_SCALE_MS = 800

/** A line lights up this long before its first word, so it is lit when the singing starts. */
internal const val LINE_LOOK_AHEAD_MS = 190L

private const val CLASSIC_STAGGER_PER_ROW_MS = 20L
private const val CLASSIC_STAGGER_MAX_MS = 200L
private const val CASCADE_STEP_MS = 45L
private const val CASCADE_STEPS = 12
private const val SEEK_CASCADE_STEPS = 6
private const val LINES_BEFORE_TARGET = 4
private const val LOOK_STAGGER_MAX_MS = 200

private const val LEAD_GAP_MIN_MS = 200L
private const val LEAD_GAP_MAX_MS = 750L
private const val LEAD_MIN_MS = 150L
private const val LEAD_MAX_MS = 750L

/** The scroll starts this much earlier again, so the cascade has arrived when the line starts. */
private const val CASCADE_LEAD_MS = 160L

private const val CLASSIC_FOCUSED_ALPHA = 0.45f
private const val CLASSIC_FAR_ALPHA = 0.3f
private val ClassicLadder = floatArrayOf(0.4f, 0.35f)

/** Whether [this] style moves whole lines the slow way: a long fade, a scale per distance and a top-down cascade. */
internal fun LyricsAnimationStyle.smoothLines(): Boolean = this == LyricsAnimationStyle.APPLE_MUSIC || this == LyricsAnimationStyle.BRACCATO

/** Whether [this] style lights a line a little before it starts. */
internal fun LyricsAnimationStyle.lightsEarly(): Boolean = smoothLines() || posesLetters()

/**
 * How bright a main line is drawn. Lines get dimmer away from the sung one and stay at the dimmest
 * past three lines; the smooth styles dim every other line the same.
 */
internal fun lyricsLineAlpha(
    smooth: Boolean,
    isSynced: Boolean,
    isActiveLine: Boolean,
    followsSong: Boolean,
    lineDistance: Int,
): Float =
    when {
        !isSynced || isActiveLine -> 1f
        smooth -> SMOOTH_UNLIT_ALPHA
        !followsSong || lineDistance == 0 -> CLASSIC_FOCUSED_ALPHA
        else -> ClassicLadder.getOrElse(lineDistance - 1) { CLASSIC_FAR_ALPHA }
    }

/**
 * A smooth-style line's size as a share of the sung line's: lines shrink in steps with their distance,
 * and all of them stay full while the user browses.
 */
internal fun smoothLineScale(
    isSynced: Boolean,
    isActiveLine: Boolean,
    followsSong: Boolean,
    lineDistance: Int,
): Float =
    when {
        isActiveLine || !followsSong -> 1f
        !isSynced -> 0.92f
        lineDistance <= 1 -> 0.97f
        lineDistance <= 3 -> 0.93f
        lineDistance == 4 -> 0.9f
        else -> 0.85f
    }

/** A row's own share of the line change: farther rows take a little longer, so the change spreads outwards. */
internal fun lineLookStaggerMs(lineDistance: Int): Int = (lineDistance * CASCADE_STEP_MS.toInt()).coerceAtMost(LOOK_STAGGER_MAX_MS)

/**
 * How the rows follow a new sung line: going forward they start one after another from [reference]
 * downwards, going back from [reference] upwards, at most [maxSteps] apart.
 */
internal class LyricsCascade(
    val down: Boolean,
    val reference: Int,
    val maxSteps: Int,
)

/**
 * The cascade for a move from [previousIndex] to [targetIndex] (list indices). Forward it starts at the
 * first row on screen, but no more than four lines above the target; after a seek it starts at the target.
 */
internal fun lyricsCascade(
    previousIndex: Int,
    targetIndex: Int,
    seek: Boolean,
    firstVisible: Int,
    lastVisible: Int,
): LyricsCascade {
    val down = targetIndex >= previousIndex
    return when {
        seek -> LyricsCascade(down, targetIndex, SEEK_CASCADE_STEPS)
        down -> LyricsCascade(true, maxOf(firstVisible, targetIndex - LINES_BEFORE_TARGET), CASCADE_STEPS)
        else -> LyricsCascade(false, minOf(lastVisible, targetIndex + LINES_BEFORE_TARGET), CASCADE_STEPS)
    }
}

/** How long a row waits before it moves: by [cascade] in the smooth styles, else outwards from the sung row. */
internal fun lyricsRowDelayMs(
    index: Int,
    activeIndex: Int,
    cascade: LyricsCascade?,
): Long {
    if (cascade == null) return (abs(index - activeIndex) * CLASSIC_STAGGER_PER_ROW_MS).coerceAtMost(CLASSIC_STAGGER_MAX_MS)
    val steps = if (cascade.down) index - cascade.reference else cascade.reference - index
    return steps.coerceIn(0, cascade.maxSteps) * CASCADE_STEP_MS
}

/**
 * How far ahead of the song the smooth styles scroll: more when the next line follows a pause, so the
 * list has moved before it starts, less when it follows straight on.
 */
internal fun lyricsScrollLeadMs(
    lines: List<LyricsEntry>,
    position: Long,
): Long {
    val next = lines.indexOfFirst { it.time > position && it.sungMainLine() }
    val previous = if (next <= 0) -1 else (next - 1 downTo 0).firstOrNull { lines[it].sungMainLine() } ?: -1
    val gap =
        if (next == -1 || previous == -1) {
            LEAD_GAP_MAX_MS
        } else {
            lines[next].time - (wordsEndBefore(lines[previous], lines[next].time) ?: lines[next].time)
        }
    val share = (gap.coerceIn(LEAD_GAP_MIN_MS, LEAD_GAP_MAX_MS) - LEAD_GAP_MIN_MS).toFloat() / (LEAD_GAP_MAX_MS - LEAD_GAP_MIN_MS)
    return (LEAD_MIN_MS + share * (LEAD_MAX_MS - LEAD_MIN_MS)).roundToLong() + CASCADE_LEAD_MS
}

/**
 * The sung lines with the next one lit [lookAheadMs] early. A line still being sung stays lit to its end;
 * without word timings only the newest line is lit, as without the look-ahead.
 */
internal fun activeLinesAhead(
    lines: List<LyricsEntry>,
    position: Long,
    hasWordTimings: Boolean,
    lookAheadMs: Long = LINE_LOOK_AHEAD_MS,
): Set<Int> {
    val now = findActiveLineIndices(lines, position)
    val starting = findActiveLineIndices(lines, position + lookAheadMs).filter { lines[it].time > position }
    if (starting.isEmpty()) return now
    if (hasWordTimings) return now + starting
    val startingMain = starting.any { !lines[it].isBackground }
    return now.filterTo(mutableSetOf()) { !startingMain || lines[it].isBackground } + starting
}

private fun LyricsEntry.sungMainLine(): Boolean = !isBackground && text.isNotBlank()
