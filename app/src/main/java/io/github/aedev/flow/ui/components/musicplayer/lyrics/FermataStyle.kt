package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import java.text.Normalizer
import kotlin.math.floor
import kotlin.math.roundToInt

private const val HOLD_MIN_MS = 900f
private const val COPY_EVERY_MS = 430f

/** Two of a letter look like a spelling mistake, three look sung, so there are never fewer than two copies. */
private const val MIN_COPIES = 2
private const val MAX_COPIES = 4
private const val SIDE_ROOM_EM = 0.7f
private const val HOP_EM = 0.13f
private const val GAP_EM = 0.1f
private const val GAP_STEPS = 8

private const val VOWELS = "aeiouáàâäãåéèêëíìîïóòôöõúùûüаеёиоуыэюяαεηιουω"
private const val CLOSING_LETTERS = "mnlрлмн"
private val KanaScripts = setOf(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)
private const val KANA_HOLD = "ー"

/** Alef and waw never join the letter after them, so an Arabic word can open there unbroken. */
private const val OPEN_ARABIC = "او"

private val CopySpring = SpringFeel(damping = 0.72f, stiffness = 420f)
private val FoldSpring = SpringFeel(damping = 0.85f, stiffness = 460f)

/**
 * Which of a word's [letters] is held, or -1 when none can be: its main vowel, leaving out a silent closing e,
 * else a y, else an m, n or l.
 */
internal fun heldLetter(letters: List<String>): Int {
    val plain = letters.map { Normalizer.normalize(it, Normalizer.Form.NFC).lowercase() }
    var vowels = plain.indices.filter { plain[it].length == 1 && plain[it] in VOWELS }
    if (vowels.size > 1 && vowels.last() == letters.lastIndex && plain.last() == "e") vowels = vowels.dropLast(1)
    if (vowels.isEmpty()) return plain.indexOf("y").takeIf { it >= 0 } ?: plain.indexOfFirst { it.length == 1 && it in CLOSING_LETTERS }
    return if (vowels.size > 1 && vowels[0] == 0 && vowels[1] > 1) vowels[1] else vowels[0]
}

/** How many times a letter [widthPx] wide is written again for a note of [durationMs] in [roomPx]; 0 when too few fit. */
internal fun heldCopies(
    durationMs: Float,
    widthPx: Float,
    roomPx: Float,
): Int {
    val wanted = ((durationMs - 420f) / COPY_EVERY_MS).roundToInt().coerceIn(MIN_COPIES, MAX_COPIES)
    val copies = minOf(wanted, floor(roomPx / widthPx).toInt())
    return if (copies < MIN_COPIES) 0 else copies
}

/** Where an Arabic [word] can open: the index of its last alef or waw with letters on both sides, or -1. */
internal fun arabicOpening(word: String): Int = word.indices.lastOrNull { word[it] in OPEN_ARABIC }?.takeIf { it > 0 } ?: -1

/** A held vowel is written again for as long as it is held, and folds back when the note ends. */
internal class FermataStyle(
    line: PosedLine,
    measurer: TextMeasurer,
    textStyle: TextStyle,
) : PosedStyle(line) {
    /** A held letter: its [glyph], the [copy] written after it, and when the first and last copies come out. */
    private class Hold(
        val word: PosedWord,
        val glyph: Int,
        val copy: TextLayoutResult,
        val width: Float,
        val copies: Int,
        val fromMs: Float,
        val toMs: Float,
        val head: TextLayoutResult?,
        val tail: TextLayoutResult?,
    ) {
        val tailWidth = tail?.size?.width?.toFloat() ?: 0f
        val stepMs = (toMs - fromMs) / (copies + 0.8f)

        fun setsOffMs(copy: Int): Float = fromMs + stepMs * (copy - 0.45f)
    }

    private val plainStyle = textStyle.copy(textAlign = TextAlign.Start)
    private val holds: Array<Hold?> = Array(line.words.size) { hold(line.words[it], it, measurer) }
    private val holdOfGlyph = arrayOfNulls<Hold>(line.glyphs.size).also { of -> holds.forEach { if (it != null) of[it.glyph] = it } }
    private val gapStrokes = Array(GAP_STEPS) { Stroke(GAP_EM * line.em * (it + 1) / GAP_STEPS, join = StrokeJoin.Round) }

    private fun hold(
        word: PosedWord,
        index: Int,
        measurer: TextMeasurer,
    ): Hold? {
        if (word.guessed || word.durationMs < HOLD_MIN_MS) return null
        val own =
            line.rows[word.row]
                .glyphs
                .filter { line.glyphs[it].word == index }
                .sortedBy { line.glyphs[it].index }
        val row = line.rows[word.row]
        val room = line.columnWidth - (row.right - row.left) + SIDE_ROOM_EM * line.em

        fun measure(text: String) = measurer.measure(text, plainStyle, maxLines = 1, softWrap = false)
        var at = 0
        var letters = own.size
        var head: TextLayoutResult? = null
        var tail: TextLayoutResult? = null
        val written: String
        if (line.glyphs[own[0]].whole) {
            val cut = if (word.rtl) arabicOpening(word.text) else -1
            if (cut < 0) return null
            written = word.text[cut].toString()
            head = measure(word.text.substring(0, cut + 1))
            tail =
                word.text
                    .substring(cut + 1)
                    .takeIf { it.isNotEmpty() }
                    ?.let(::measure)
            letters = 1
        } else {
            val texts =
                own.map { i ->
                    line.glyphs[i]
                        .letter
                        ?.layout
                        ?.layoutInput
                        ?.text
                        ?.text ?: word.text
                }
            if (texts.last().codePoints().allMatch { Character.UnicodeScript.of(it) in KanaScripts }) {
                at = own.lastIndex
                written = KANA_HOLD
            } else {
                at = heldLetter(texts)
                if (at < 0) return null
                written = texts[at]
            }
        }
        val copy = measure(written)
        val width = copy.size.width * 0.97f
        val copies = heldCopies(word.durationMs, width, room)
        if (copies == 0) return null
        return Hold(
            word = word,
            glyph = own[at],
            copy = copy,
            width = width,
            copies = copies,
            fromMs = word.startMs + minOf(at * 62f, word.durationMs * 0.25f),
            toMs = word.endMs - minOf((letters - 1 - at) * 70f + 60f, word.durationMs * 0.25f),
            head = head,
            tail = tail,
        )
    }

    /** How far copy [copy] of the letter has slid out from under the one before it. */
    private fun out(
        hold: Hold,
        copy: Int,
    ): Float = CopySpring.at(line.nowMs - hold.setsOffMs(copy)) * (1f - FoldSpring.at(line.nowMs - hold.word.endMs)) * line.strength

    override fun pose() {
        line.glyphs.forEachIndexed { i, glyph ->
            if (glyph.word < 0) return@forEachIndexed
            val word = line.words[glyph.word]
            val hold = holds[glyph.word]
            val lift = noteLift(word, glyph, line.nowMs, if (hold != null) 0f else word.held)
            line.dy[i] = (lift * easeOff(line.releasedMs(glyph), 70f) + runClimb(word, line.nowMs) * 0.6f) * line.em * line.strength
            if (hold != null && hold.glyph == i) {
                var opened = 0f
                for (copy in 1..hold.copies) opened += out(hold, copy)
                line.extra[i] = opened * hold.width
            }
        }
        line.reflow()
        // Room is made beside the held letter, which itself stays put against the letters before it.
        val dir = if (line.rtl) -1f else 1f
        holds.forEach { if (it != null) line.dx[it.glyph] -= dir * line.extra[it.glyph] / 2f }
    }

    override fun moveFronts() {
        super.moveFronts()
        if (line.exitMs >= 0f) return
        holds.forEachIndexed { i, hold ->
            if (hold == null || line.nowMs < hold.word.startMs || line.nowMs >= hold.word.endMs) return@forEachIndexed
            line.fronts[i] = heldFront(hold)
            line.frontPlaced[i] = true
        }
    }

    /** The front waits in the held letter, moving on with each copy, and takes the last letters as the note ends. */
    private fun heldFront(hold: Hold): Float {
        val word = hold.word
        val glyph = line.glyphs[hold.glyph]
        val now = line.nowMs
        val half = line.halfFeather
        val opened = line.extra[hold.glyph]
        val headEnd =
            if (hold.head !=
                null
            ) {
                word.width - hold.tailWidth
            } else if (word.rtl) {
                word.right - glyph.left
            } else {
                glyph.right - word.left
            }
        val letterStart = headEnd - if (hold.head != null) hold.width else glyph.width
        val waits = headEnd - half
        val into =
            when {
                now < hold.fromMs -> mix(-half, letterStart - half, (now - word.startMs) / (hold.fromMs - word.startMs))
                now < hold.toMs -> mix(letterStart - half, waits, smoothStep(hold.fromMs, hold.fromMs + hold.stepMs, now)) + opened
                else -> mix(waits, word.width + half, (now - hold.toMs) / (word.endMs - hold.toMs).coerceAtLeast(1f)) + opened
            }
        val last = line.rows[word.row].glyphs.last { line.glyphs[it].word == glyph.word }
        return if (word.rtl) word.right + line.dx[last] - into else word.left + line.dx[word.firstGlyph] + into
    }

    override fun DrawScope.drawPass(pass: GlyphPass) {
        for (i in line.glyphs.indices) {
            val hold = holdOfGlyph[i]
            if (hold != null && line.nowMs >= hold.fromMs && line.extra[i] > 0.5f) {
                // The gaps between copies are cut out of a layer of their own, so whatever is behind the line shows.
                withLineLayer(line, 1f) { drawHeld(hold, pass) }
            } else {
                drawGlyph(line, i, pass)
            }
        }
    }

    private fun DrawScope.drawHeld(
        hold: Hold,
        pass: GlyphPass,
    ) {
        val i = hold.glyph
        val glyph = line.glyphs[i]
        val dir = if (hold.word.rtl) -1f else 1f
        val left = glyph.left + line.dx[i]
        val beside =
            if (hold.head != null) {
                left + hold.tailWidth
            } else if (hold.word.rtl) {
                left
            } else {
                left + glyph.width - hold.width
            }
        val base = line.rows[glyph.row].baseline - line.dy[i]
        val folding = line.nowMs >= hold.word.endMs || line.exitMs >= 0f
        hold.tail?.let { drawPiece(it, left - line.extra[i], hold.tailWidth, base, i, pass) }

        var far = 0f
        for (copy in 1..hold.copies) far += out(hold, copy) * hold.width
        for (copy in hold.copies downTo 1) {
            val slid = out(hold, copy)
            val shown = if (folding) smoothStep(0.3f, 0.92f, slid) else 1f
            val ms = line.nowMs - hold.setsOffMs(copy)
            if (slid > 0.02f && shown > 0.02f) {
                val hop = HOP_EM * line.em * easeOn(ms, 45f) * easeOff(ms - 130f, 75f)
                val x = beside + dir * far
                cutGap(hold, copy, folding) { stroke ->
                    translate(x, base - hop - hold.copy.firstBaseline) { drawInk(hold.copy, Color.Black, null, BlendMode.DstOut, stroke) }
                }
                drawPiece(hold.copy, x, hold.width, base - hop, i, pass, if (folding) shown else 1f)
            }
            far -= slid * hold.width
        }
        val head = hold.head
        if (head != null) {
            cutGap(hold, 0, folding) { stroke ->
                translate(beside, base - head.firstBaseline) { drawInk(head, Color.Black, null, BlendMode.DstOut, stroke) }
            }
            drawPiece(head, beside, head.size.width.toFloat(), base, i, pass)
        } else {
            cutGap(hold, 0, folding) { stroke -> drawGlyphShape(line, i, stroke, BlendMode.DstOut) }
            drawGlyph(line, i, pass)
        }
    }

    /** While the next copy comes out from under [copy], a thin gap keeps the two apart; it closes as they do. */
    private inline fun cutGap(
        hold: Hold,
        copy: Int,
        folding: Boolean,
        cut: (Stroke) -> Unit,
    ) {
        if (folding || copy >= hold.copies) return
        val next = out(hold, copy + 1)
        if (next >= 0.93f) return
        val step = (minOf(1f, next * hold.width * 0.55f / (GAP_EM * line.em)) * GAP_STEPS).toInt()
        if (step > 0) cut(gapStrokes[step - 1])
    }

    private fun DrawScope.drawPiece(
        layout: TextLayoutResult,
        left: Float,
        width: Float,
        baseline: Float,
        index: Int,
        pass: GlyphPass,
        shown: Float = 1f,
    ) {
        val glyph = line.glyphs[index]
        val front = line.frontIn(index, left, left + width)
        val color = pass.colorAt(front, line.lit(glyph), line.exitMs >= 0f)
        val brush = if (front.isFinite()) pass.brushFor(line, glyph) else null
        if (brush == null && !color.isSpecified) return
        brush?.moveTo(front - left)
        translate(left, baseline - layout.firstBaseline) {
            drawInk(layout, if (shown < 1f && color.isSpecified) color.copy(alpha = color.alpha * shown) else color, brush)
        }
    }
}
