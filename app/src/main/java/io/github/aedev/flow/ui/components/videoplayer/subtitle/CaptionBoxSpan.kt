package io.github.aedev.flow.ui.components.videoplayer.subtitle

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.style.LineBackgroundSpan

/**
 * One rounded box, with an optional border, behind a whole caption. Media3's caption painter has
 * no corner radius: it fills its window with `drawRect` and the text background with a
 * `BackgroundColorSpan` per line. This span rides on the cue's text instead, so Media3 still lays
 * out and draws the text, edges, ruby and placement exactly as before.
 *
 * Media3 draws the text once, or twice when the edge is an outline, raised or depressed: an edge
 * copy of the layout first, then the text over it. Both copies carry this span, so it draws on the
 * first pass of each draw only; drawn on the second it would cover the edge, and drawn on both it
 * would double a see-through fill.
 */
internal class CaptionBoxSpan(
    fillColor: Int,
    borderColor: Int,
    private val cornerRadiusPx: Float,
    private val borderWidthPx: Float,
    private val passesPerDraw: Int,
) : LineBackgroundSpan {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillColor }
    private val stroke =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = borderColor
            strokeWidth = borderWidthPx
        }
    private val rect = RectF()
    private var passesStarted = 0
    private var boxTop = 0

    override fun drawBackground(
        canvas: Canvas,
        paint: Paint,
        left: Int,
        right: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        lineNumber: Int,
    ) {
        if (lineNumber == 0) {
            passesStarted++
            boxTop = top
        }
        if (!CaptionBoxPass.drawsOn(passesStarted - 1, passesPerDraw)) return
        if (end < text.length) return
        val box = CaptionBoxGeometry.of(left, right, boxTop, bottom, paint.textSize, borderWidthPx, cornerRadiusPx)
        rect.set(box.left, box.top, box.right, box.bottom)
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, fill)
        if (borderWidthPx > 0f) {
            rect.inset(box.strokeInset, box.strokeInset)
            val radius = (cornerRadiusPx - box.strokeInset).coerceAtLeast(0f)
            canvas.drawRoundRect(rect, radius, radius, stroke)
        }
    }
}

/** Which of Media3's text passes carries the box. */
internal object CaptionBoxPass {
    fun perDraw(edgeType: SubtitleEdgeType): Int =
        when (edgeType) {
            SubtitleEdgeType.OUTLINE, SubtitleEdgeType.RAISED, SubtitleEdgeType.DEPRESSED -> 2
            SubtitleEdgeType.NONE, SubtitleEdgeType.DROP_SHADOW -> 1
        }

    /** [passIndex] counts every pass since the span was made; each draw adds [passesPerDraw] of them. */
    fun drawsOn(
        passIndex: Int,
        passesPerDraw: Int,
    ): Boolean = passIndex % passesPerDraw.coerceAtLeast(1) == 0
}

/**
 * The box around a caption laid out between [left] and [right], from [top] to [bottom]. It pads
 * the sides as Media3 pads its own window (an eighth of the text size), then grows by the border
 * and by how far a rounded corner reaches in, so neither crowds the text. The top and bottom stay
 * on the text's lines because Media3 clips the canvas there; [strokeInset] keeps the border inside.
 */
internal data class CaptionBoxGeometry(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val strokeInset: Float,
) {
    companion object {
        private const val SIDE_PADDING_RATIO = 0.125f

        /** A quarter circle reaches in about 0.3 of its radius where the text's corners sit. */
        private const val CORNER_CLEARANCE_RATIO = 0.3f

        fun of(
            left: Int,
            right: Int,
            top: Int,
            bottom: Int,
            textSizePx: Float,
            borderWidthPx: Float,
            cornerRadiusPx: Float = 0f,
        ): CaptionBoxGeometry {
            val padding = Math.round(textSizePx * SIDE_PADDING_RATIO) + borderWidthPx + cornerRadiusPx * CORNER_CLEARANCE_RATIO
            return CaptionBoxGeometry(
                left = left - padding,
                top = top.toFloat(),
                right = right + padding,
                bottom = bottom.toFloat(),
                strokeInset = borderWidthPx / 2f,
            )
        }
    }
}
