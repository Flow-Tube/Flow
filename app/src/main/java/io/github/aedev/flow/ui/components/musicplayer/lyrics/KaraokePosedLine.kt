package io.github.aedev.flow.ui.components.musicplayer.lyrics

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import io.github.aedev.flow.data.local.LyricsAnimationStyle
import kotlin.math.roundToInt

/** How far around its box a posed line may draw, in em: Vibrato's line below, a lifted run above. */
internal const val POSED_OVERSCAN_EM = 0.6f

/** Whether [this] style poses every letter itself and lights its line early, so its first word can wind up. */
internal fun LyricsAnimationStyle.posesLetters(): Boolean =
    when (this) {
        LyricsAnimationStyle.FERMATA,
        LyricsAnimationStyle.VIBRATO,
        LyricsAnimationStyle.MARCATO,
        LyricsAnimationStyle.LEGATO,
        LyricsAnimationStyle.PIZZICATO,
        -> true

        else -> false
    }

/** The line drawing of [style] for [line], or null for the styles that don't pose letters. */
internal fun posedStyle(
    style: LyricsAnimationStyle,
    line: PosedLine,
    feels: EdgeFeels,
    measurer: TextMeasurer,
    textStyle: TextStyle,
): PosedStyle? =
    when (style) {
        LyricsAnimationStyle.FERMATA -> FermataStyle(line, measurer, textStyle)
        LyricsAnimationStyle.VIBRATO -> VibratoStyle(line, feels)
        LyricsAnimationStyle.MARCATO -> MarcatoStyle(line, feels)
        LyricsAnimationStyle.LEGATO -> LegatoStyle(line)
        LyricsAnimationStyle.PIZZICATO -> PizzicatoStyle(line)
        else -> null
    }

/**
 * One layer of a line's letters: [sung] and [unsung] ink with the fronts between them. Ink left unspecified is
 * not drawn. A pass without fronts draws every letter that isn't fully sung in [unsung].
 */
internal class GlyphPass(
    val sung: Color,
    val unsung: Color,
    val forward: FrontBrush? = null,
    val backward: FrontBrush? = null,
    val blend: BlendMode = BlendMode.SrcOver,
)

/** The passes a posed line paints with, made once per colour change. A translucent unsung colour gets a layer of its own. */
internal class PosedInk(
    val sung: Color,
    unsung: Color,
    forward: FrontBrush,
    backward: FrontBrush,
) {
    val layerAlpha = if (needsUnsungLayer(unsung)) unsung.alpha else 1f
    val below = if (layerAlpha < 1f) GlyphPass(sung = Color.Unspecified, unsung = unsung.copy(alpha = 1f)) else null
    val letters = GlyphPass(sung, if (below == null) unsung else Color.Unspecified, forward, backward)
}

/** Draws [style]'s line at the time it was last moved to. */
internal fun DrawScope.drawPosedLine(
    style: PosedStyle,
    ink: PosedInk,
) {
    style.pose()
    style.moveFronts()
    with(style) { draw(ink) }
}

/** Every letter of the line, the unsung ones under the sung ones when they need their own layer. */
internal fun DrawScope.drawLetters(
    style: PosedStyle,
    ink: PosedInk,
) {
    ink.below?.let { below -> withLineLayer(style.line, ink.layerAlpha) { with(style) { drawPass(below) } } }
    with(style) { drawPass(ink.letters) }
}

/** A layer over the whole line and the room around it that posed letters use. */
internal inline fun DrawScope.withLineLayer(
    line: PosedLine,
    alpha: Float,
    block: DrawScope.() -> Unit,
) {
    val over = line.em * POSED_OVERSCAN_EM
    val canvas = drawContext.canvas.nativeCanvas
    val saved = canvas.saveLayerAlpha(-over, -over, size.width + over, size.height + over, (alpha * 255f).roundToInt())
    try {
        block()
    } finally {
        canvas.restoreToCount(saved)
    }
}

private val CutPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }

/** What [block] draws is cut out of the layer below it, by [alpha]. */
internal inline fun DrawScope.cutOut(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    alpha: Float,
    block: DrawScope.() -> Unit,
) {
    val canvas = drawContext.canvas.nativeCanvas
    val saved = saveCut(canvas, left, top, right, bottom, alpha)
    try {
        block()
    } finally {
        canvas.restoreToCount(saved)
    }
}

internal fun saveCut(
    canvas: android.graphics.Canvas,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    alpha: Float,
): Int {
    CutPaint.alpha = (alpha * 255f).roundToInt()
    return canvas.saveLayer(left, top, right, bottom, CutPaint)
}

/** Letter [index] of the line where its style put it. */
internal fun DrawScope.drawGlyph(
    line: PosedLine,
    index: Int,
    pass: GlyphPass,
) {
    val glyph = line.glyphs[index]
    val dx = line.dx[index]
    val scale = line.scale[index]
    val reach = glyph.width * scale / 2f
    val front = line.frontIn(index, glyph.centre + dx - reach, glyph.centre + dx + reach)
    val color = pass.colorAt(front, line.lit(glyph), line.exitMs >= 0f)
    val brush = if (front.isFinite()) pass.brushFor(line, glyph) else null
    if (brush == null && !color.isSpecified) return
    val localFront = if (brush == null) 0f else glyph.centre + (front - glyph.centre - dx) / scale
    placed(line, index) { drawAtRest(line, glyph, color, brush, localFront, pass.blend) }
}

/** The letter's shape alone, for cutting around it. */
internal fun DrawScope.drawGlyphShape(
    line: PosedLine,
    index: Int,
    drawStyle: DrawStyle,
    blend: BlendMode,
) {
    placed(line, index) { drawAtRest(line, line.glyphs[index], Color.Black, null, 0f, blend, drawStyle) }
}

private inline fun DrawScope.placed(
    line: PosedLine,
    index: Int,
    block: DrawScope.() -> Unit,
) {
    val glyph = line.glyphs[index]
    val row = line.layouts[glyph.row]
    val pivot = Offset(glyph.centre, row.layout.firstBaseline)
    withTransform({
        translate(line.dx[index], row.dy - line.dy[index])
        if (line.turn[index] != 0f) rotate(line.turn[index], pivot)
        if (line.scale[index] != 1f) scale(line.scale[index], line.scale[index], pivot)
    }) { block() }
}

private fun DrawScope.drawAtRest(
    line: PosedLine,
    glyph: PosedGlyph,
    color: Color,
    brush: FrontBrush?,
    front: Float,
    blend: BlendMode,
    drawStyle: DrawStyle = Fill,
) {
    val letter = glyph.letter
    if (letter != null) {
        brush?.moveTo(front - letter.dx)
        translate(letter.dx, letter.dy) { drawInk(letter.layout, color, brush, blend, drawStyle) }
        return
    }
    val cell = glyph.cell ?: return
    val over = line.em * POSED_OVERSCAN_EM
    brush?.moveTo(front)
    clipRect(left = cell.clipLeft, top = -over, right = cell.clipRight, bottom = size.height + over) {
        drawInk(line.layouts[glyph.row].layout, color, brush, blend, drawStyle)
    }
}

internal fun DrawScope.drawInk(
    layout: TextLayoutResult,
    color: Color,
    brush: FrontBrush?,
    blend: BlendMode = BlendMode.SrcOver,
    // Never null: the layout's paint keeps the style of its last drawing, which may have been an outline.
    drawStyle: DrawStyle = Fill,
) {
    if (brush == null) {
        drawText(layout, color = color, drawStyle = drawStyle, blendMode = blend)
    } else {
        // The layout's paint keeps the alpha of the last colour drawn with it.
        drawText(layout, brush = brush, alpha = 1f, drawStyle = drawStyle, blendMode = blend)
    }
}

/** The flat colour of a piece whose front is at [front], [lit] of the sung colour left, or unspecified for none. */
internal fun GlyphPass.colorAt(
    front: Float,
    lit: Float,
    exiting: Boolean,
): Color =
    when {
        forward == null -> if (front == FRONT_PAST && !exiting) Color.Unspecified else unsung
        front != FRONT_PAST -> unsung
        lit >= 1f -> sung
        unsung.isSpecified -> lerp(unsung, sung, lit)
        lit <= 0f -> Color.Unspecified
        else -> sung.copy(alpha = sung.alpha * lit)
    }

internal fun GlyphPass.brushFor(
    line: PosedLine,
    glyph: PosedGlyph,
): FrontBrush? = if (glyph.word >= 0 && line.words[glyph.word].rtl) backward else forward
