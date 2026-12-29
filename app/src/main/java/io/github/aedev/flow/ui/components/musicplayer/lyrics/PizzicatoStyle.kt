package io.github.aedev.flow.ui.components.musicplayer.lyrics

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** How long before its word a string is pulled down; the line lights early enough for the first one. */
private const val PULL_MS = 110f
private const val HERTZ_SHORT = 6.2f
private const val HERTZ_LONG = 3.1f
private const val DECAY_QUICK_MS = 105f
private const val DECAY_SLOW_MS = 330f
private const val OVERTONE = 0.3f
private const val BOWED = 0.34f
private const val RINGS_FOR_MS = 1_600f

/** Every word is a plucked string: pulled down just before it is sung, let go on time, it swings and dies away. */
internal class PizzicatoStyle(
    line: PosedLine,
) : PosedStyle(line) {
    override fun pose() {
        line.words.forEach { word ->
            val ms = line.nowMs - word.startMs
            if (ms > -PULL_MS && ms < word.durationMs + RINGS_FOR_MS) pluck(word, ms)
        }
    }

    private fun pluck(
        word: PosedWord,
        ms: Float,
    ) {
        val length = word.width / line.em
        val tall = stringHeight(length, word.durationMs)
        val middle: Float
        var overtone = 0f
        if (ms < 0f) {
            middle = -tall * smoothStep(-PULL_MS, -10f, ms)
        } else {
            val hertz = mix(HERTZ_SHORT, HERTZ_LONG, ((length - 0.8f) / 3.4f).coerceIn(0f, 1f))
            val decay = mix(DECAY_QUICK_MS, DECAY_SLOW_MS, smoothStep(120f, 900f, word.durationMs))
            val turn = 2f * PI.toFloat() * hertz * ms / 1_000f
            val bowed = BOWED * word.held * smoothStep(0f, 380f, ms) * (1f - smoothStep(word.durationMs - 220f, word.durationMs + 60f, ms))
            middle = -tall * cos(turn) * (exp(-ms / decay) + bowed)
            overtone = tall * OVERTONE * sin(2f * turn) * exp(-ms / (decay * 0.6f))
        }
        val count = line.rows[word.row].glyphs.last - word.firstGlyph + 1
        for (i in word.firstGlyph until word.firstGlyph + minOf(count, word.letters)) {
            val glyph = line.glyphs[i]
            if (line.words[glyph.word] !== word) return
            val single = glyph.letter == null
            val along = PI.toFloat() * if (single) 0.5f else ((glyph.centre - word.left) / word.width).coerceIn(0.02f, 0.98f)
            line.dy[i] = (middle * sin(along) + overtone * sin(2f * along)) * line.em * line.strength
            if (single) return
            val slope = (middle * cos(along) + 2f * overtone * cos(2f * along)) * PI.toFloat() / maxOf(1.2f, length)
            line.turn[i] = -Math.toDegrees(atan(slope).toDouble()).toFloat() * line.strength
        }
    }
}

/** How far a word [lengthEm] long and sung for [durationMs] is pulled, in em. */
internal fun stringHeight(
    lengthEm: Float,
    durationMs: Float,
): Float = (0.07f + 0.045f * lengthEm).coerceIn(0.09f, 0.22f) * mix(0.6f, 1f, smoothStep(110f, 480f, durationMs))
