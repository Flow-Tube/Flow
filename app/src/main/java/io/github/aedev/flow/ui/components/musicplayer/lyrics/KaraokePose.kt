package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** A line letting go does so in reading order, this long from its first letter to its last. */
private const val RELEASE_SWEEP_MS = 260f

/** A line cut off before its last word ended first finishes its fill, for this long. */
internal const val POSED_CUT_FILL_MS = 180f
internal const val POSED_EXIT_MS = 940
private const val POSED_SETTLE_MS = 200f

/** A span of text that moves as one: a letter, or a whole word in a script whose letters join. Sizes are in px at rest. */
internal class PosedGlyph(
    val row: Int,
    val word: Int,
    val index: Int,
    val left: Float,
    val right: Float,
    val from: Float,
    val litAtMs: Float,
    val whole: Boolean,
    val cell: KaraokeCell? = null,
    val letter: KaraokeLetter? = null,
) {
    val width = right - left
    val centre = (left + right) / 2f
}

/** A word's part on one row. Times are in ms from the line's first word. */
internal class PosedWord(
    val startMs: Float,
    val endMs: Float,
    val row: Int,
    val left: Float,
    val right: Float,
    val rtl: Boolean,
    val letters: Int,
    val held: Float,
    val group: Int = -1,
    val groupEndMs: Float = 0f,
    val text: String = "",
    val guessed: Boolean = false,
) {
    val durationMs = (endMs - startMs).coerceAtLeast(1f)
    val width = (right - left).coerceAtLeast(1f)

    /** How long the voice stays on each letter: 0 for rap, 1 for a slow song. */
    val pace = smoothStep(45f, 240f, durationMs / letters.coerceAtLeast(1))
    var firstGlyph = 0

    fun arrivesMs(glyph: PosedGlyph): Float = startMs + durationMs * glyph.from
}

internal class PosedRow(
    val glyphs: IntRange,
    val words: IntArray,
    val left: Float,
    val right: Float,
    val baseline: Float,
)

/**
 * A lyric line as the styles that pose every letter see it, with each letter's place this frame: how far it
 * has moved ([dx], and [dy] upwards), grown and turned, and how much wider it is than at rest ([extra]).
 */
internal class PosedLine(
    val glyphs: Array<PosedGlyph>,
    val words: Array<PosedWord>,
    val rows: Array<PosedRow>,
    val rtl: Boolean,
    val anchor: Float,
    val em: Float,
    val halfFeather: Float,
    val columnWidth: Float,
    val layouts: List<KaraokeRow> = emptyList(),
) {
    val dx = FloatArray(glyphs.size)
    val dy = FloatArray(glyphs.size)
    val scale = FloatArray(glyphs.size)
    val turn = FloatArray(glyphs.size)
    val extra = FloatArray(glyphs.size)

    /** Where the front is in each word, in px, and whether that already counts how far the word's letters moved. */
    val fronts = FloatArray(words.size)
    val frontPlaced = BooleanArray(words.size)

    var nowMs = 0f
        private set

    /** How long the line has been letting go, or -1 while it is sung. */
    var exitMs = -1f
        private set
    private var exitWaitMs = 0f

    /** How much of its motion the line still has: it runs out as the line finishes letting go. */
    var strength = 1f
        private set

    fun moveTo(
        nowMs: Float,
        exitMs: Float,
    ) {
        this.nowMs = nowMs
        this.exitMs = exitMs
        val cutOff = exitMs >= 0f && nowMs - exitMs < (words.lastOrNull()?.endMs ?: 0f) - POSED_CUT_FILL_MS / 2f
        exitWaitMs = if (cutOff) POSED_CUT_FILL_MS else 0f
        strength = if (exitMs < 0f) 1f else 1f - smoothStep(POSED_EXIT_MS - POSED_SETTLE_MS, POSED_EXIT_MS.toFloat(), exitMs)
        dx.fill(0f)
        dy.fill(0f)
        scale.fill(1f)
        turn.fill(0f)
        extra.fill(0f)
    }

    /** How long ago [glyph] began to let go, negative before it does. */
    fun releasedMs(glyph: PosedGlyph): Float {
        if (exitMs < 0f) return -1f
        val row = rows[glyph.row]
        val along = ((glyph.centre - row.left) / (row.right - row.left).coerceAtLeast(1f)).coerceIn(0f, 1f)
        return exitMs - exitWaitMs - RELEASE_SWEEP_MS * (glyph.row + if (rtl) 1f - along else along) / rows.size
    }

    /** How much of the sung colour [glyph] still shows. */
    fun lit(glyph: PosedGlyph): Float = if (exitMs < 0f) 1f else 1f - smoothStep(60f, 440f, releasedMs(glyph))

    /** The small step up a sung letter keeps, in em, in the styles that spend their motion elsewhere. */
    fun sungStep(
        glyph: PosedGlyph,
        highEm: Float,
    ): Float {
        if (glyph.word < 0) return 0f
        return highEm * easeOn(nowMs - words[glyph.word].arrivesMs(glyph), 48f) * easeOff(releasedMs(glyph), 70f)
    }

    /**
     * Moves each row's letters over by the [extra] width of the ones before them, so grown letters push their
     * neighbours. The row stays where its alignment holds it, or still at [heldAt], a place per row.
     */
    fun reflow(heldAt: FloatArray? = null) {
        rows.forEachIndexed { r, row ->
            var pushed = 0f
            var still = 0f
            for (i in row.glyphs) {
                dx[i] = pushed + extra[i] / 2f
                if (heldAt != null) {
                    val glyph = glyphs[i]
                    still += extra[i] * ((heldAt[r] - glyph.left) / glyph.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
                pushed += extra[i]
            }
            val shift = if (heldAt != null) still else pushed * anchor
            for (i in row.glyphs) dx[i] -= shift
        }
    }

    /**
     * Where the front stands for a piece of [glyph] drawn from [left] to [right], in px, or [FRONT_AHEAD] or
     * [FRONT_PAST] when its soft edge isn't in it.
     */
    fun frontIn(
        glyph: Int,
        left: Float,
        right: Float,
    ): Float {
        val posed = glyphs[glyph]
        if (posed.word < 0) return if (exitMs >= 0f || nowMs >= posed.litAtMs) FRONT_PAST else FRONT_AHEAD
        val front = fronts[posed.word]
        if (front == FRONT_AHEAD || front == FRONT_PAST) return front
        val x = if (frontPlaced[posed.word]) front else front + dx[glyph]
        val half = halfFeather * scale[glyph]
        val into = if (words[posed.word].rtl) right - x else x - left
        return if (into + half <= 0f) {
            FRONT_AHEAD
        } else if (into - half >= right - left) {
            FRONT_PAST
        } else {
            x
        }
    }
}

/** A style that places every letter of a line from the song's time. One is made per laid-out line. */
internal abstract class PosedStyle(
    val line: PosedLine,
) {
    /** Fills in where every letter is at the line's time. */
    abstract fun pose()

    /** Draws the posed line. */
    open fun DrawScope.draw(ink: PosedInk) = drawLetters(this@PosedStyle, ink)

    /** Draws every letter once in [pass]. */
    open fun DrawScope.drawPass(pass: GlyphPass) {
        for (i in line.glyphs.indices) drawGlyph(line, i, pass)
    }

    /** Moves the fronts of the words being sung; called once the letters are in place. */
    open fun moveFronts() {
        line.words.forEachIndexed { i, word ->
            line.frontPlaced[i] = false
            line.fronts[i] = frontOf(word)
        }
    }

    protected fun frontOf(word: PosedWord): Float {
        val sung = (line.nowMs - word.startMs) / word.durationMs
        val progress = if (line.exitMs < 0f) sung else maxOf(sung, line.exitMs / POSED_CUT_FILL_MS)
        if (progress <= 0f) return FRONT_AHEAD
        if (progress >= 1f) return FRONT_PAST
        val into = voiceFrontPx(progress, word.width, line.halfFeather)
        return if (word.rtl) word.right - into else word.left + into
    }
}

private const val NOTE_REST_EM = 0.044f

/**
 * How high a letter stands on its note's own envelope, in em: the longer the note, the higher and slower it
 * rises, and a [held] one stays up, swaying, until it ends.
 */
internal fun noteLift(
    word: PosedWord,
    glyph: PosedGlyph,
    nowMs: Float,
    held: Float = word.held,
): Float {
    val pace = word.pace
    val arrives = word.arrivesMs(glyph) - mix(20f, 70f, pace)
    val ms = nowMs - arrives
    val tau = mix(23f, 88f, pace)
    val up = easeOn(ms, tau)
    val peak = mix(0.09f, 0.185f, pace)
    val sustain = mix(NOTE_REST_EM, peak * 0.74f, held)
    var lift = up * (sustain + (peak - sustain) * easeOff(ms - tau * 3.2f, tau * 2.1f))
    if (held > 0f) {
        val sway = sin(2 * PI * (nowMs - word.startMs) / 1_250f - glyph.index * 0.75f).toFloat()
        lift += 0.022f * held * up * sway * smoothStep(0f, 260f, ms - tau * 3f)
    }
    val rest = NOTE_REST_EM * up
    lift = rest + (lift - rest) * easeOff(nowMs - maxOf(word.endMs, arrives + tau * 4f), mix(52f, 135f, pace))
    val dip = (ms + 62f) / 48f
    return lift - 0.02f * pace * exp(-dip * dip)
}

/** How high a syllable of a run stands above the first, in em, until the run ends. */
internal fun runClimb(
    word: PosedWord,
    nowMs: Float,
): Float {
    if (word.group < 1) return 0f
    return 0.045f * word.group.coerceAtMost(4) * easeOn(nowMs - word.startMs + 40f, 40f) * (1f - RunFall.at(nowMs - word.groupEndMs))
}

private val RunFall = SpringFeel(damping = 0.6f, stiffness = 420f)

/** The line of [geometry] in the form the posed styles use, for text of [em] px and a front [featherPx] wide. */
internal fun posedLine(
    geometry: KaraokeGeometry,
    anchor: Float,
    em: Float,
    featherPx: Float,
    columnWidth: Float,
): PosedLine {
    val origin = geometry.words.firstOrNull()?.startMs ?: 0L
    val wordOfCell = IntArray(geometry.cells.size) { -1 }
    val words = mutableListOf<PosedWord>()
    geometry.cells.forEachIndexed { i, cell ->
        val word = geometry.words.getOrNull(cell.word) ?: return@forEachIndexed
        val start = (word.startMs - origin).toFloat()
        val duration = (word.endMs - word.startMs).toFloat()
        wordOfCell[i] = words.size
        words +=
            PosedWord(
                startMs = start + duration * cell.startFraction,
                endMs = start + duration * (cell.startFraction + cell.widthFraction),
                row = cell.row,
                left = cell.inkLeft,
                right = cell.inkRight,
                rtl = cell.rtl,
                letters = cell.letters?.size ?: cell.text.codePointCount(0, cell.text.length),
                held = word.held,
                group = word.group,
                groupEndMs = (word.groupEndMs - origin).toFloat(),
                text = cell.text,
                guessed = geometry.timingsGuessed,
            )
    }
    val glyphs = mutableListOf<PosedGlyph>()
    val rows =
        geometry.rowOrder.mapIndexed { r, order ->
            val first = glyphs.size
            order.forEach { i ->
                val cell = geometry.cells[i]
                val word = wordOfCell[i]
                if (word >= 0) words[word].firstGlyph = glyphs.size
                val letters = cell.letters
                if (letters == null) {
                    val before = geometry.words.getOrNull(cell.wordBefore)
                    glyphs +=
                        PosedGlyph(
                            row = r,
                            word = word,
                            index = 0,
                            left = cell.inkLeft,
                            right = cell.inkRight,
                            from = 0f,
                            litAtMs = if (before == null) Float.MAX_VALUE else (before.endMs - origin).toFloat(),
                            whole = cell.text.codePointCount(0, cell.text.length) > 1,
                            cell = cell,
                        )
                } else {
                    letters.forEachIndexed { k, letter ->
                        glyphs +=
                            PosedGlyph(
                                row = r,
                                word = word,
                                index = if (cell.rtl) letters.lastIndex - k else k,
                                left = letter.inkLeft,
                                right = letter.inkLeft + (letter.to - letter.from) * geometry.words[cell.word].inkWidth,
                                from = (letter.from - cell.startFraction) / cell.widthFraction,
                                litAtMs = 0f,
                                whole = false,
                                cell = cell,
                                letter = letter,
                            )
                    }
                }
            }
            val row = geometry.rows[r]
            PosedRow(
                glyphs = first until glyphs.size,
                words = words.indices.filter { words[it].row == r }.toIntArray(),
                left = order.firstOrNull()?.let { geometry.cells[it].inkLeft } ?: 0f,
                right = order.lastOrNull()?.let { geometry.cells[it].inkRight } ?: 0f,
                baseline = row.dy + row.layout.firstBaseline,
            )
        }
    return PosedLine(
        glyphs = glyphs.toTypedArray(),
        words = words.toTypedArray(),
        rows = rows.toTypedArray(),
        // The words' own direction: a line of Arabic is laid out as a left-to-right paragraph in a left-to-right app.
        rtl = words.count { it.rtl } * 2 > words.size,
        anchor = anchor,
        em = em,
        halfFeather = featherPx / 2f,
        columnWidth = columnWidth,
        layouts = geometry.rows,
    )
}
