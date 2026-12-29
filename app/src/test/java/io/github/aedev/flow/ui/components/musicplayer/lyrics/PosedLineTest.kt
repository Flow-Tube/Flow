package io.github.aedev.flow.ui.components.musicplayer.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.abs

class PosedLineTest {
    private val em = 100f

    /** Words of 50 px letters, 40 px apart, each given as its letters, start and end. */
    private fun line(
        vararg words: Triple<Int, Float, Float>,
        rtl: Boolean = false,
    ): PosedLine {
        val glyphs = mutableListOf<PosedGlyph>()
        val total = words.sumOf { it.first * 50 } + 40 * (words.size - 1)
        var x = 0f
        val posed =
            words.mapIndexed { w, (letters, start, end) ->
                val width = letters * 50f
                val left = if (rtl) total - x - width else x
                x += width + 40f
                PosedWord(start, end, 0, left, left + width, rtl, letters, heldShare(end - start))
            }
        posed.indices.sortedBy { posed[it].left }.forEach { w ->
            val word = posed[w]
            word.firstGlyph = glyphs.size
            for (k in 0 until word.letters) {
                val index = if (rtl) word.letters - 1 - k else k
                val left = word.left + k * 50f
                glyphs += PosedGlyph(0, w, index, left, left + 50f, index / word.letters.toFloat(), 0f, whole = false)
            }
        }
        val row = PosedRow(glyphs.indices, posed.indices.toList().toIntArray(), 0f, total.toFloat(), 90f)
        return PosedLine(glyphs.toTypedArray(), posed.toTypedArray(), arrayOf(row), rtl, 0.5f, em, 45f, 1_000f)
    }

    private val song =
        arrayOf(Triple(3, 0f, 140f), Triple(6, 140f, 500f), Triple(4, 500f, 2_700f), Triple(1, 3_000f, 3_200f))

    private fun styles(line: PosedLine) = listOf(LegatoStyle(line), PizzicatoStyle(line), VibratoStyle(line, EdgeFeels()))

    @Test
    fun `letters never jump between two frames`() {
        listOf(false, true).forEach { rtl ->
            styles(line(*song, rtl = rtl)).forEach { style ->
                val line = style.line
                var before: List<FloatArray>? = null
                var t = -200f
                while (t < 5_000f) {
                    line.moveTo(t, -1f)
                    style.pose()
                    val now = listOf(line.dx.copyOf(), line.dy.copyOf(), line.scale.map { it * em }.toFloatArray(), line.turn.copyOf())
                    before?.forEachIndexed { k, old ->
                        old.indices.forEach { assertThat(abs(old[it] - now[k][it])).isLessThan(8f) }
                    }
                    before = now
                    t += 8f
                }
            }
        }
    }

    @Test
    fun `a line that has let go rests exactly where plain text is`() {
        styles(line(*song)).forEach { style ->
            val line = style.line
            line.moveTo(3_200f + POSED_EXIT_MS, POSED_EXIT_MS.toFloat())
            style.pose()
            assertThat((line.dx + line.dy + line.turn).all { abs(it) < 1e-3f }).isTrue()
            assertThat(line.scale.all { abs(it - 1f) < 1e-4f }).isTrue()
            assertThat(line.glyphs.all { line.lit(it) == 0f }).isTrue()
        }
    }

    @Test
    fun `a word starts unlit, ends lit, and a cut-off line finishes its fill`() {
        val line = line(*song)
        val style = LegatoStyle(line)

        fun frontAt(
            now: Float,
            exit: Float = -1f,
        ): Float {
            line.moveTo(now, exit)
            style.moveFronts()
            return line.fronts[1]
        }
        assertThat(frontAt(140f)).isEqualTo(FRONT_AHEAD)
        assertThat(frontAt(320f)).isWithin(0.01f).of(line.words[1].left + 150f)
        assertThat(frontAt(500f)).isEqualTo(FRONT_PAST)
        assertThat(frontAt(200f + POSED_CUT_FILL_MS, exit = POSED_CUT_FILL_MS)).isEqualTo(FRONT_PAST)
        assertThat(line.lit(line.glyphs.first())).isEqualTo(1f)
    }

    @Test
    fun `the voice reaches each word on time and never turns back`() {
        listOf(false, true).forEach { rtl ->
            val line = line(*song, rtl = rtl)
            val path = VoicePath(line.words.toList(), rtl)
            val dir = if (rtl) -1f else 1f
            var before = dir * path.at(0f)
            var t = 0f
            while (t <= 3_200f) {
                val now = dir * path.at(t)
                assertThat(now).isAtLeast(before - 0.01f)
                before = now
                t += 8f
            }
            assertThat(path.at(2_700f)).isWithin(0.01f).of(line.words[2].tail(rtl))
            assertThat(path.at(3_000f)).isWithin(0.01f).of(line.words[3].head(rtl))
        }
    }

    @Test
    fun `overlapping word times don't break the voice's path`() {
        val path = VoicePath(line(Triple(2, 0f, 500f), Triple(2, 300f, 400f), Triple(2, 400f, 800f)).words.toList(), rtl = false)
        (0..900 step 10).forEach { assertThat(path.at(it.toFloat()).isFinite()).isTrue() }
    }

    @Test
    fun `a springing edge is on its word when the next one takes over smoothly`() {
        val edge = SpringEdge(floatArrayOf(0f, 600f, 700f), floatArrayOf(100f, 300f, 400f), 0f, EdgeFeels().normal)
        assertThat(edge.at(0f)).isEqualTo(0f)
        assertThat(edge.at(599f)).isWithin(2f).of(100f)
        assertThat(edge.at(700f)).isWithin(4f).of(edge.at(699f))
        assertThat(edge.at(3_000f)).isWithin(0.01f).of(400f)
    }

    @Test
    fun `the held letter is the word's main vowel`() {
        fun held(word: String) = heldLetter(word.map { it.toString() })
        assertThat(held("Stay")).isEqualTo(2)
        assertThat(held("name")).isEqualTo(1)
        assertThat(held("away")).isEqualTo(2)
        assertThat(held("Oh,")).isEqualTo(0)
        assertThat(held("my")).isEqualTo(1)
        assertThat(held("hmm")).isEqualTo(1)
        assertThat(held("shh")).isEqualTo(-1)
        assertThat(heldLetter(listOf("n", "e\u0301"))).isEqualTo(1)
    }

    @Test
    fun `a held letter is written two to four times more, or not at all`() {
        assertThat(heldCopies(900f, 50f, 500f)).isEqualTo(2)
        assertThat(heldCopies(5_000f, 50f, 500f)).isEqualTo(4)
        assertThat(heldCopies(5_000f, 50f, 160f)).isEqualTo(3)
        assertThat(heldCopies(5_000f, 50f, 90f)).isEqualTo(0)
    }

    @Test
    fun `an Arabic word opens only after a letter that never joins the next`() {
        assertThat(arabicOpening("الصباح")).isEqualTo(4)
        assertThat(arabicOpening("معي")).isEqualTo(-1)
        assertThat(arabicOpening("ابق")).isEqualTo(-1)
    }
}
