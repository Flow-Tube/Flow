package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText

/** How high the letters of a Cadence line rise at their crest, as a share of the font size. */
internal const val CADENCE_PEAK_EM = 0.11f

/** Where the fill's front is when it has not reached a stretch of text yet, and when it has left it behind. */
internal const val FRONT_AHEAD = Float.NEGATIVE_INFINITY
internal const val FRONT_PAST = Float.POSITIVE_INFINITY

/** The colours and fronts a Cadence line paints with, made once per colour change. */
internal class CadenceInk(
    val sung: Color,
    val unsung: Color,
    val forward: FrontBrush,
    val backward: FrontBrush,
    val fadeForward: FrontBrush,
    val fadeBackward: FrontBrush,
    val glows: Array<Shadow>,
    val shrinkingGlows: Array<Shadow>? = null,
) {
    val layered = needsUnsungLayer(unsung)
    val solidUnsung = unsung.copy(alpha = 1f)
}

/** Where a Cadence frame is: the playheads it reads and how far the line's own motion has come. */
internal class CadenceFrame {
    var position = Long.MIN_VALUE
    var liftClock = Long.MIN_VALUE
    var exit = -1f
    var lineLift = 0f
    var peakPx = 0f
    var fontPx = 0f
    var featherPx = 0f
    var anchor = 0f
    var overscan = 0f
    var glow = false
    var motion = CadenceMotion
    val pose = HeldLetterPose()

    /** The unsung colour of a line letting go, read as it draws, or unspecified to keep [CadenceInk.unsung]. */
    var restingUnsung = Color.Unspecified

    /** [clock] as [word]'s trailing front sees it: a style whose fill lags the timing reads the word later. */
    fun wordClock(
        clock: Long,
        word: KaraokeWord,
    ): Long = if (motion.fillLag == 0f) clock else clock - (motion.fillLag * (word.endMs - word.startMs)).toLong()
}

/**
 * One frame of a Cadence line: the fill front as Classic draws it, letters that rise as the front
 * reaches them, held notes and hyphen runs that grow from their baseline while the rest of the row
 * moves over, and, once the next line starts ([CadenceFrame.exit] at or above 0), a fill that
 * completes and a sung colour that fades out. Everything is read from [geometry] and [frame].
 */
internal fun DrawScope.drawCadenceLine(
    geometry: KaraokeGeometry,
    ink: CadenceInk,
    frame: CadenceFrame,
) {
    reflowRows(geometry, frame)
    val exiting = frame.exit >= 0f
    if (exiting) {
        val unsung = if (frame.restingUnsung.isSpecified) frame.restingUnsung else ink.unsung
        if (needsUnsungLayer(unsung)) {
            withAlphaLayer(unsung.alpha, frame.overscan) {
                for (index in geometry.cells.indices) drawCell(geometry, index, frame, unsung.copy(alpha = 1f), null)
            }
        } else {
            for (index in geometry.cells.indices) drawCell(geometry, index, frame, unsung, null)
        }
        val litAlpha = exitLitAlpha(frame.exit, frame.motion)
        if (litAlpha <= 0f) return
        withAlphaLayer(litAlpha, frame.overscan) {
            for (index in geometry.cells.indices) {
                val cell = geometry.cells[index]
                val front = frontInCell(geometry, index, frame)
                if (frame.glow && ink.shrinkingGlows != null) {
                    val cellProgress = cellFillProgress(cell, fillProgress(geometry, index, frame))
                    drawShrinkingGlow(geometry, index, frame, ink.shrinkingGlows, cellProgress, cellLiftPx(geometry, index, frame))
                }
                when {
                    front == FRONT_PAST -> {
                        drawCell(geometry, index, frame, ink.sung, null)
                    }

                    front != FRONT_AHEAD -> {
                        drawCell(
                            geometry,
                            index,
                            frame,
                            ink.sung,
                            frontBrushAt(cell, front, ink.fadeForward, ink.fadeBackward),
                        )
                    }
                }
            }
        }
        return
    }
    if (ink.layered) {
        withAlphaLayer(ink.unsung.alpha, frame.overscan) {
            for (index in geometry.cells.indices) {
                if (frontInCell(geometry, index, frame) != FRONT_PAST) {
                    drawCell(geometry, index, frame, ink.solidUnsung, null)
                }
            }
        }
    }
    for (index in geometry.cells.indices) {
        val cell = geometry.cells[index]
        val progress = fillProgress(geometry, index, frame)
        val front = frontInCell(geometry, index, frame)
        if (frame.glow && ink.shrinkingGlows != null) {
            val cellProgress = cellFillProgress(cell, progress)
            drawShrinkingGlow(geometry, index, frame, ink.shrinkingGlows, cellProgress, cellLiftPx(geometry, index, frame))
        } else if (frame.glow) {
            drawGlow(geometry, index, frame, ink.glows, progress)
        }
        when {
            front == FRONT_PAST -> drawCell(geometry, index, frame, ink.sung, null)
            front == FRONT_AHEAD -> if (!ink.layered) drawCell(geometry, index, frame, ink.unsung, null)
            else -> drawCell(geometry, index, frame, ink.sung, frontBrushAt(cell, front, ink.forward, ink.backward))
        }
    }
}

private fun fillProgress(
    geometry: KaraokeGeometry,
    index: Int,
    frame: CadenceFrame,
): Float {
    if (frame.position == Long.MIN_VALUE) return 0f
    val cell = geometry.cells[index]
    val word = geometry.words.getOrNull(cell.word)
    val position = if (word == null) frame.position else frame.wordClock(frame.position, word)
    val progress = wordFillProgress(geometry, cell, word, position, isCurrent = true)
    return if (frame.exit >= 0f) maxOf(progress, exitFill(frame.exit, frame.motion)) else progress
}

/** How far the front is into a cell from where its word starts, in px, or [FRONT_AHEAD] or [FRONT_PAST] when it isn't in it. */
private fun frontInCell(
    geometry: KaraokeGeometry,
    index: Int,
    frame: CadenceFrame,
): Float {
    val cell = geometry.cells[index]
    val width = cell.inkRight - cell.inkLeft
    val progress = fillProgress(geometry, index, frame)
    val word = geometry.words.getOrNull(cell.word)
    if (!frame.motion.followsVoice || word == null || progress <= 0f || progress >= 1f) {
        val share = cellFillProgress(cell, progress)
        return if (share <= 0f) {
            FRONT_AHEAD
        } else if (share >= 1f) {
            FRONT_PAST
        } else {
            width * share
        }
    }
    val half = frame.featherPx / 2f
    val front = voiceFrontPx(progress, word.inkWidth, half) - cell.startFraction * word.inkWidth
    return if (front + half <= 0f) {
        FRONT_AHEAD
    } else if (front - half >= width) {
        FRONT_PAST
    } else {
        front
    }
}

private fun frontBrushAt(
    cell: KaraokeCell,
    front: Float,
    forward: FrontBrush,
    backward: FrontBrush,
): FrontBrush {
    val brush = if (cell.rtl) backward else forward
    brush.moveTo(if (cell.rtl) cell.inkRight - front else cell.inkLeft + front)
    return brush
}

/**
 * Sizes every word for this frame and moves each row's cells so grown words push their neighbours
 * aside instead of overlapping them, keeping the row where its alignment holds it.
 */
private fun reflowRows(
    geometry: KaraokeGeometry,
    frame: CadenceFrame,
) {
    val settle = if (frame.exit >= 0f) 1f - frame.exit else 1f
    for (index in geometry.words.indices) {
        val word = geometry.words[index]
        val motion = frame.motion
        val grown =
            if (frame.position == Long.MIN_VALUE || geometry.timingsGuessed || (motion.swellSplitWordsOnly && !word.split)) {
                1f
            } else {
                val swell = heldNoteSwell(frame.position, word.startMs, word.endMs, motion)
                if (motion.crescendo) swell * crescendoScale(frame.position, word) else swell
            }
        geometry.wordScale[index] = 1f + (grown - 1f) * settle
    }
    for (row in geometry.rowOrder.indices) {
        val order = geometry.rowOrder[row]
        var pushed = 0f
        order.forEach { index ->
            val cell = geometry.cells[index]
            val scale = geometry.wordScale.getOrElse(cell.word) { 1f }
            val extra = (cell.inkRight - cell.inkLeft) * (scale - 1f)
            geometry.cellScale[index] = scale
            geometry.cellDx[index] = pushed + extra / 2f
            pushed += extra
        }
        val shift = -pushed * frame.anchor
        order.forEach { geometry.cellDx[it] += shift }
    }
}

private fun cellLiftPx(
    geometry: KaraokeGeometry,
    index: Int,
    frame: CadenceFrame,
): Float {
    val cell = geometry.cells[index]
    return liftPx(geometry.words.getOrNull(cell.word), cell.startFraction, cell.startFraction + cell.widthFraction, frame)
}

/** How high a span of a word stands, from its share [from] to [to] of the word, in pixels. */
private fun liftPx(
    word: KaraokeWord?,
    from: Float,
    to: Float,
    frame: CadenceFrame,
): Float {
    if (word == null || frame.liftClock == Long.MIN_VALUE || frame.lineLift == 0f) return 0f
    val feather = frame.featherPx / 2f / word.inkWidth
    val clock = frame.wordClock(frame.liftClock, word)
    val lift =
        if (frame.motion.followsVoice) {
            voiceLift(clock, word, from, to, feather, frame.motion)
        } else {
            rippleLift(clock, word.startMs, word.endMs, from, to, feather, frame.motion)
        }
    return lift * frame.peakPx * frame.lineLift
}

private fun DrawScope.drawCell(
    geometry: KaraokeGeometry,
    index: Int,
    frame: CadenceFrame,
    color: Color,
    brush: FrontBrush?,
) {
    val cell = geometry.cells[index]
    val row = geometry.rows[cell.row]
    val word = geometry.words.getOrNull(cell.word)
    val grow = geometry.cellScale[index]
    val start = cell.startFraction
    val end = cell.startFraction + cell.widthFraction
    val letters = cell.letters
    val emphasis = if (frame.motion.heldWordEmphasis) word?.emphasis else null
    val perLetter =
        letters != null &&
            word != null &&
            frame.liftClock != Long.MIN_VALUE &&
            frame.wordClock(frame.liftClock, word).let { clock ->
                val feather = frame.featherPx / 2f / word.inkWidth
                val settled =
                    emphasis?.endMs(word.startMs, letters.size) ?: rippleSettledMs(word.startMs, word.endMs, end, feather, frame.motion)
                clock >= rippleTouchMs(word.startMs, word.endMs, start, feather, frame.motion) && clock < settled
            }
    withTransform({
        wobble(word, cell.groupCx + geometry.cellDx[index], frame)
        translate(geometry.cellDx[index], row.dy)
        if (grow != 1f) scale(grow, grow, Offset((cell.inkLeft + cell.inkRight) / 2f, row.layout.firstBaseline))
    }) {
        if (perLetter) {
            val front = brush?.x ?: 0f
            val clock = frame.wordClock(frame.liftClock, word!!)
            val feather = frame.featherPx / 2f / word.inkWidth
            letters!!.forEachIndexed { i, letter ->
                if (emphasis != null) {
                    emphasis.pose(frame.pose, clock, word.startMs, i, letters.size, frame.peakPx, frame.fontPx, frame.lineLift)
                } else {
                    val phase = ripplePhase(clock, word.startMs, word.endMs, letter.from, letter.to, feather, frame.motion)
                    frame.pose.liftPx = liftPx(word, letter.from, letter.to, frame)
                    frame.pose.dxPx = 0f
                    frame.pose.scale = 1f + (letterPopScale(phase, word.endMs - word.startMs, frame.motion) - 1f) * frame.lineLift
                }
                val pop = frame.pose.scale
                val dx = letter.dx + frame.pose.dxPx
                translate(left = dx, top = letter.dy - frame.pose.liftPx) {
                    brush?.moveTo(front - dx)
                    if (pop == 1f) {
                        paint(letter.layout, color, brush)
                    } else {
                        withTransform({ scale(pop, pop, Offset(letter.layout.size.width / 2f, letter.layout.firstBaseline)) }) {
                            paint(letter.layout, color, brush)
                        }
                    }
                }
            }
        } else {
            val lift = liftPx(word, start, end, frame)
            clipRect(left = cell.clipLeft, top = -frame.overscan, right = cell.clipRight, bottom = size.height + frame.overscan) {
                translate(top = -lift) { paint(row.layout, color, brush) }
            }
        }
    }
}

private fun DrawScope.paint(
    layout: TextLayoutResult,
    color: Color,
    brush: FrontBrush?,
) {
    if (brush == null) {
        drawText(layout, color = color)
    } else {
        // The layout's paint keeps the alpha of the last colour drawn with it.
        drawText(layout, brush = brush, alpha = 1f)
    }
}

private fun DrawScope.drawGlow(
    geometry: KaraokeGeometry,
    index: Int,
    frame: CadenceFrame,
    glows: Array<Shadow>,
    progress: Float,
) {
    val cell = geometry.cells[index]
    val glowLayout = cell.glow ?: return
    val word = geometry.words.getOrNull(cell.word)
    val emphasis = if (frame.motion.heldWordEmphasis) word?.emphasis else null
    val level = if (emphasis != null && word != null) emphasis.glowLevel(frame.liftClock, word.startMs) else heldNoteGlowLevel(progress)
    if (level < 0) return
    val row = geometry.rows[cell.row]
    val lift = liftPx(word, cell.startFraction, cell.startFraction + cell.widthFraction, frame)
    val grow = geometry.cellScale[index]
    withTransform({
        wobble(word, cell.groupCx + geometry.cellDx[index], frame)
        translate(geometry.cellDx[index], row.dy)
        if (grow != 1f) scale(grow, grow, Offset((cell.inkLeft + cell.inkRight) / 2f, row.layout.firstBaseline))
    }) {
        translate(
            left = cell.inkLeft - glowLayout.inkLeft(),
            top = row.layout.firstBaseline - glowLayout.firstBaseline - lift,
        ) {
            // The word alone can shape differently from its row, so only its blur is drawn.
            drawText(glowLayout, color = Color.Transparent, shadow = glows[level])
        }
    }
}
