package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas

private const val PAD_EM = 0.17f
private const val HEIGHT_EM = 1.13f
private const val HELD_HEIGHT_EM = 0.07f
private const val CENTRE_EM = 0.355f
private const val STEP_EM = 0.03f

/** How far short of the first word's end the mark's front edge begins, as a share of the word. */
private const val FIRST_LEAP = 0.6f

/** How much of the mark shows through a letter on it that isn't sung yet. */
private const val UNSUNG_MARK = 0.4f

/**
 * A solid mark leaps onto each word just before it is sung: its front edge goes first and its back edge
 * follows, so it stretches on the way. The letters on it are cut out of it, so any background shows through.
 */
internal class MarcatoStyle(
    line: PosedLine,
    feels: EdgeFeels,
) : PosedStyle(line) {
    private class Row(
        val index: Int,
        val words: List<PosedWord>,
        val front: SpringEdge,
        val back: SpringEdge,
    ) {
        val presence = RowPresence()
        var shows = false
        var left = 0f
        var right = 0f
        var top = 0f
        var bottom = 0f
        var radius = 0f
    }

    private val rows =
        line.rows.indices.mapNotNull { r ->
            val words = line.wordsOfRow(r)
            if (words.isEmpty()) return@mapNotNull null
            val pad = PAD_EM * line.em
            val first = words.first()
            val short = first.tail(line.rtl, pad) - (if (line.rtl) -1f else 1f) * FIRST_LEAP * first.width
            Row(
                index = r,
                words = words,
                front = wordEdge(words, feels.fast, short) { it.tail(line.rtl, pad) },
                back = wordEdge(words, feels.normal, first.head(line.rtl, pad)) { it.head(line.rtl, pad) },
            )
        }
    private val unsungCut = GlyphPass(sung = Color.Unspecified, unsung = Color.Black)
    private val sungCut =
        GlyphPass(
            sung = Color.Black,
            unsung = Color.Unspecified,
            forward = frontBrush(line.halfFeather * 2f, Color.Black, Color.Transparent),
            backward = frontBrush(line.halfFeather * 2f, Color.Transparent, Color.Black),
            blend = BlendMode.DstOut,
        )

    override fun pose() {
        line.glyphs.forEachIndexed { i, glyph ->
            if (glyph.word < 0) return@forEachIndexed
            val word = line.words[glyph.word]
            val arrives = word.arrivesMs(glyph)
            val down = easeOff(line.nowMs - maxOf(word.endMs, arrives + 120f), 80f)
            line.dy[i] = STEP_EM * line.em * easeOn(line.nowMs - arrives, 40f) * down * line.strength
        }
        rows.forEach(::placeMark)
    }

    private fun placeMark(row: Row) {
        val now = line.nowMs
        val em = line.em
        row.shows = row.presence.update(row.words, now)
        if (!row.shows) return
        val dir = if (line.rtl) -1f else 1f
        val front = row.front.at(now)
        var back = row.back.at(now)
        if (row.presence.outMs > 0f) back = mix(back, front - dir * 0.2f * em, smoothStep(0f, 300f, row.presence.outMs))
        val held = heldNow(row.words[row.front.stepAt(now)], now)
        val leaving = 1f - 0.65f * smoothStep(120f, 330f, row.presence.outMs)
        val height = (HEIGHT_EM + HELD_HEIGHT_EM * held) * em * mix(0.55f, 1f, row.presence.enter) * leaving
        val centre = line.rows[row.index].baseline - CENTRE_EM * em
        row.left = minOf(back, front)
        row.right = maxOf(back, front)
        row.top = centre - height / 2f
        row.bottom = centre + height / 2f
        row.radius = minOf(mix(0.5f, 0.29f, held) * height, (row.right - row.left) / 2f)
    }

    override fun DrawScope.draw(ink: PosedInk) {
        if (rows.none { it.shows }) {
            drawLetters(this@MarcatoStyle, ink)
            return
        }
        withLineLayer(line, 1f) {
            drawLetters(this@MarcatoStyle, ink)
            rows.forEach { if (it.shows) drawMark(it, Color.Black, it.presence.alpha * line.strength, BlendMode.DstOut) }
        }
        rows.forEach { if (it.shows) drawCutMark(it, ink) }
    }

    private fun DrawScope.drawCutMark(
        row: Row,
        ink: PosedInk,
    ) {
        val canvas = drawContext.canvas.nativeCanvas
        val alpha = (row.presence.alpha * line.strength * 255f).toInt()
        val saved = canvas.saveLayerAlpha(row.left - 1f, row.top - 1f, row.right + 1f, row.bottom + 1f, alpha)
        try {
            drawMark(row, ink.sung, 1f, BlendMode.SrcOver)
            cutOut(row.left, row.top, row.right, row.bottom, 1f - UNSUNG_MARK) { drawMarked(row, unsungCut) }
            drawMarked(row, sungCut)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun DrawScope.drawMark(
        row: Row,
        color: Color,
        alpha: Float,
        blend: BlendMode,
    ) {
        drawRoundRect(
            color = color,
            topLeft = Offset(row.left, row.top),
            size = Size(row.right - row.left, row.bottom - row.top),
            cornerRadius = CornerRadius(row.radius),
            alpha = alpha,
            blendMode = blend,
        )
    }

    private fun DrawScope.drawMarked(
        row: Row,
        pass: GlyphPass,
    ) {
        for (i in line.rows[row.index].glyphs) {
            val glyph = line.glyphs[i]
            if (glyph.left < row.right && glyph.right > row.left) drawGlyph(line, i, pass)
        }
    }
}
