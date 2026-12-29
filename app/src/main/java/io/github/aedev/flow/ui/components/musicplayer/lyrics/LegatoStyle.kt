package io.github.aedev.flow.ui.components.musicplayer.lyrics

import kotlin.math.abs
import kotlin.math.exp

/** How much a letter under the voice grows and how wide the voice reaches, in em, from rap to a slow song. */
private const val GROW_QUICK = 0.14f
private const val GROW_SLOW = 0.26f
private const val REACH_QUICK_EM = 0.85f
private const val REACH_SLOW_EM = 1.35f
private const val HELD_GROW = 0.25f
private const val HELD_REACH = 0.3f
private const val RAISE_EM = 0.03f

/** Joined scripts grow as whole words, so they grow less. */
private const val WHOLE_WORD_SHARE = 0.6f

/** The voice glides along the line like a lens: letters grow as it passes and make room for each other. */
internal class LegatoStyle(
    line: PosedLine,
) : PosedStyle(line) {
    private class Row(
        val index: Int,
        val words: List<PosedWord>,
        val path: VoicePath,
    )

    private val rows =
        line.rows.indices.mapNotNull { r ->
            line.wordsOfRow(r).takeIf { it.isNotEmpty() }?.let { Row(r, it, VoicePath(it, line.rtl)) }
        }
    private val voiceAt = FloatArray(line.rows.size)

    override fun pose() {
        rows.forEach(::poseRow)
        line.reflow(voiceAt)
    }

    private fun poseRow(row: Row) {
        val now = line.nowMs
        val path = row.path
        val at = path.at(now.coerceIn(path.startMs - 200f, path.endMs + 200f))
        voiceAt[row.index] = at
        val on = smoothStep(path.startMs - 240f, path.startMs + 60f, now) * (1f - smoothStep(path.endMs - 30f, path.endMs + 300f, now))
        if (on <= 0f) return
        val pace = blended(row.words, now) { it.pace }
        val held = blended(row.words, now) { it.held }
        val grow = mix(GROW_QUICK, GROW_SLOW, pace) * (1f + HELD_GROW * held) * on
        val reach = mix(REACH_QUICK_EM, REACH_SLOW_EM, pace) * (1f + HELD_REACH * held) * line.em
        for (i in line.rows[row.index].glyphs) {
            val glyph = line.glyphs[i]
            val away = if (glyph.whole) maxOf(0f, abs(glyph.centre - at) - glyph.width * 0.3f) else glyph.centre - at
            val near = exp(-(away / reach) * (away / reach) / 2f) * if (glyph.whole) WHOLE_WORD_SHARE else 1f
            line.scale[i] = 1f + grow * near * line.strength
            line.dy[i] = RAISE_EM * near * on * line.em * line.strength
            line.extra[i] = glyph.width * (line.scale[i] - 1f)
        }
    }

    /** [value] of the word at [now], blending from the middle of one word to the middle of the next. */
    private inline fun blended(
        words: List<PosedWord>,
        now: Float,
        value: (PosedWord) -> Float,
    ): Float {
        for (i in 0 until words.lastIndex) {
            val next = (words[i + 1].startMs + words[i + 1].endMs) / 2f
            if (now >= next) continue
            return mix(value(words[i]), value(words[i + 1]), smoothStep((words[i].startMs + words[i].endMs) / 2f, next, now))
        }
        return value(words.last())
    }
}
