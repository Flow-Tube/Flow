package io.github.aedev.flow.ui.components.musicplayer.lyrics

/** The edges that jump between words set off this long before each one starts. */
internal const val EDGE_LEAD_MS = 70f

/** Words this close together are sung as one: the voice glides over the gap between them. */
private const val JOINED_GAP_MS = 70f

/** Where the voice is along one row, smoothed so it never changes speed with a jerk. */
internal class VoicePath(
    words: List<PosedWord>,
    rtl: Boolean,
) {
    private val times: FloatArray
    private val places: FloatArray
    private val slopes: FloatArray
    val startMs: Float
    val endMs: Float

    init {
        val knots = mutableListOf<Pair<Float, Float>>()

        fun add(
            ms: Float,
            x: Float,
        ) {
            knots += maxOf(ms, knots.lastOrNull()?.first ?: ms) to x
        }
        words.forEachIndexed { i, word ->
            val before = words.getOrNull(i - 1)
            if (before != null && word.startMs - before.endMs < JOINED_GAP_MS) {
                add((word.startMs + before.endMs) / 2f, (before.tail(rtl) + word.head(rtl)) / 2f)
            } else {
                if (before != null) add(before.endMs, before.tail(rtl))
                add(word.startMs, word.head(rtl))
            }
        }
        add(words.last().endMs, words.last().tail(rtl))
        times = FloatArray(knots.size) { knots[it].first }
        places = FloatArray(knots.size) { knots[it].second }
        val steps = FloatArray(knots.size - 1) { (places[it + 1] - places[it]) / (times[it + 1] - times[it]).coerceAtLeast(1f) }
        slopes =
            FloatArray(knots.size) { i ->
                val a = steps.getOrNull(i - 1) ?: steps[i]
                val b = steps.getOrNull(i) ?: a
                if (a * b <= 0f) 0f else 2f * a * b / (a + b)
            }
        startMs = times.first()
        endMs = times.last()
    }

    fun at(ms: Float): Float {
        val last = times.lastIndex
        if (ms <= times[0]) return places[0] + slopes[0] * (ms - times[0])
        if (ms >= times[last]) return places[last] + slopes[last] * (ms - times[last])
        var i = 0
        while (ms > times[i + 1]) i++
        val span = (times[i + 1] - times[i]).coerceAtLeast(1f)
        val s = ((ms - times[i]) / span).coerceIn(0f, 1f)
        val s2 = s * s
        val s3 = s2 * s
        return (2f * s3 - 3f * s2 + 1f) * places[i] + (s3 - 2f * s2 + s) * span * slopes[i] +
            (3f * s2 - 2f * s3) * places[i + 1] + (s3 - s2) * span * slopes[i + 1]
    }
}

/** Where a word starts and ends in the line's reading direction, moved outwards by [pad]. */
internal fun PosedWord.head(
    rtl: Boolean,
    pad: Float = 0f,
): Float = if (rtl) right + pad else left - pad

internal fun PosedWord.tail(
    rtl: Boolean,
    pad: Float = 0f,
): Float = if (rtl) left - pad else right + pad

/** How much of a held note is being sung in [word] right now, opening and closing smoothly. */
internal fun heldNow(
    word: PosedWord,
    nowMs: Float,
): Float = word.held * smoothStep(0f, 480f, nowMs - word.startMs) * (1f - smoothStep(-60f, 180f, nowMs - word.endMs))

/** How a mark that follows the sung words along one row comes and goes. */
internal class RowPresence {
    var alpha = 0f
        private set
    var enter = 0f
        private set

    /** How long ago the row's last word ended, negative before. */
    var outMs = 0f
        private set

    /** Reads the row at [nowMs]; false when nothing shows there. */
    fun update(
        words: List<PosedWord>,
        nowMs: Float,
    ): Boolean {
        val begin = words.first().startMs - EDGE_LEAD_MS
        outMs = nowMs - words.last().endMs
        enter = smoothStep(begin, begin + 110f, nowMs)
        alpha = enter * (1f - smoothStep(160f, 330f, outMs))
        return alpha > 0f
    }
}

/** An edge over [words] that sets off for each one's [target] just before the word starts. */
internal fun wordEdge(
    words: List<PosedWord>,
    feel: SpringFeel,
    startAt: Float,
    target: (PosedWord) -> Float,
): SpringEdge =
    SpringEdge(
        beginsMs = FloatArray(words.size) { words[it].startMs - EDGE_LEAD_MS },
        targets = FloatArray(words.size) { target(words[it]) },
        startAt = startAt,
        feel = feel,
    )

internal fun PosedLine.wordsOfRow(row: Int): List<PosedWord> = rows[row].words.map { words[it] }
