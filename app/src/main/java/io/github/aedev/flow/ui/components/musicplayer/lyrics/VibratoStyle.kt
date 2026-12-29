package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sin

/** One dp in em at the lyrics sheet's 36 sp, so the line keeps its proportions at any text size. */
private const val DP_EM = 1f / 36f

/** The measures of Material's wavy progress indicator: 40 dp from crest to crest with a 4 dp stroke, one wave a second. */
private const val WAVE_LENGTH_EM = 40f * DP_EM
private const val STROKE_EM = 4f * DP_EM
private const val WAVE_HIGH_EM = 3f * DP_EM
private const val WAVE_MS = 1_000f
private const val BELOW_EM = 0.355f

/** How much of its wave the line keeps under a word that isn't held. */
private const val QUIET_WAVE = 0.14f
private const val POINTS_PER_WAVE = 24f
private const val PAD_EM = 0.02f
private const val MIN_REACH_EM = 0.62f
private const val STEP_EM = 0.044f

/** A line runs under the word being sung and waves while a note is held, with the letters afloat on it. */
internal class VibratoStyle(
    line: PosedLine,
    feels: EdgeFeels,
) : PosedStyle(line) {
    private class Row(
        val index: Int,
        val words: List<PosedWord>,
        val path: VoicePath,
        val back: SpringEdge,
    )

    private val pad = PAD_EM * line.em
    private val rows =
        line.rows.indices.mapNotNull { r ->
            val words = line.wordsOfRow(r)
            if (words.isEmpty()) return@mapNotNull null
            val back = wordEdge(words, feels.normal, words.first().head(line.rtl, pad)) { it.head(line.rtl, pad) }
            Row(r, words, VoicePath(words, line.rtl), back)
        }
    private val presence = RowPresence()
    private val wave = Path()
    private val stroke = Stroke(STROKE_EM * line.em, cap = StrokeCap.Round, join = StrokeJoin.Round)

    private fun waveAt(x: Float): Float = sin(2 * PI * (x / (WAVE_LENGTH_EM * line.em) - line.nowMs / WAVE_MS)).toFloat()

    override fun pose() {
        line.glyphs.forEachIndexed { i, glyph ->
            if (glyph.word < 0) return@forEachIndexed
            val word = line.words[glyph.word]
            val afloat =
                word.held * smoothStep(0f, 420f, line.nowMs - word.startMs) * (1f - smoothStep(-40f, 260f, line.nowMs - word.endMs))
            val float = if (afloat > 0f) afloat * WAVE_HIGH_EM * 0.85f * waveAt(glyph.centre) else 0f
            line.dy[i] = (float + line.sungStep(glyph, STEP_EM)) * line.em * line.strength
        }
    }

    override fun DrawScope.draw(ink: PosedInk) {
        drawLetters(this@VibratoStyle, ink)
        rows.forEach { row -> if (presence.update(row.words, line.nowMs)) drawWave(row, ink) }
    }

    private fun DrawScope.drawWave(
        row: Row,
        ink: PosedInk,
    ) {
        val em = line.em
        val now = line.nowMs
        val dir = if (line.rtl) -1f else 1f
        val step = row.back.stepAt(now)
        val word = row.words[step]
        var back = row.back.at(now)
        var front = row.path.at(now.coerceIn(row.path.startMs, row.path.endMs)) + dir * pad
        val before = minOf(MIN_REACH_EM * em, row.words.getOrElse(step - 1) { word }.width)
        val reach = mix(before, minOf(MIN_REACH_EM * em, word.width), smoothStep(0f, 130f, now - row.back.beginMs(step))) + 2f * pad
        if (dir * (front - back) < reach) front = back + dir * reach
        val limit = row.words.last().tail(line.rtl, pad)
        front = if (dir > 0f) minOf(front, limit) else maxOf(front, limit)
        if (presence.outMs > 0f) back = mix(back, front - dir * 0.2f * em, smoothStep(0f, 300f, presence.outMs))

        val cap = STROKE_EM * em / 2f
        val left = minOf(back, front) + cap
        val right = maxOf(left + 1f, maxOf(back, front) - cap)
        val points = ceil(abs(right - left) / (WAVE_LENGTH_EM * em) * POINTS_PER_WAVE).toInt().coerceAtLeast(2)
        val high = WAVE_HIGH_EM * em * mix(QUIET_WAVE, 1f, heldNow(word, now)) * line.strength
        val y = line.rows[row.index].baseline + BELOW_EM * em
        wave.rewind()
        for (i in 0..points) {
            val x = mix(left, right, i.toFloat() / points)
            if (i == 0) wave.moveTo(x, y - high * waveAt(x)) else wave.lineTo(x, y - high * waveAt(x))
        }
        drawPath(wave, ink.sung, alpha = presence.alpha * line.strength, style = stroke)
    }
}
