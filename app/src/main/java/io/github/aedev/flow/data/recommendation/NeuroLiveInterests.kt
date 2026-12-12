/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 *
 * This recommendation algorithm (FlowNeuroEngine) is the intellectual property
 * of the Flow project. Any use of this code in other projects must
 * explicitly credit "Flow Android Client" and link back to the original repository.
 */

package io.github.aedev.flow.data.recommendation

import kotlin.math.pow
import kotlin.math.roundToInt

/** A played video as the live-interest test keeps it: what its title is about and when it was played. */
internal class LivePlay(
    val vector: FloatArray,
    val at: Long,
)

/** A row of the watch history, for filling in the plays from before following live interests was switched on. */
internal class LiveTitlePlay(
    val videoId: String,
    val title: String,
    val at: Long,
)

/** Where a card's subject stands against the viewer's recent plays, whatever is done about it. */
internal enum class LiveTier { LIVE, FADING, PASSED }

/**
 * How far the viewer's own opens allow fading and passed subjects to be moved down, each from 0
 * (not at all) to 1 (as far as the rule goes). Nothing is moved down for a viewer whose opens have
 * not shown they open such cards less than cards on live subjects.
 */
internal data class LiveStrength(
    val passed: Double,
    val fading: Double,
) {
    companion object {
        val NONE = LiveStrength(0.0, 0.0)
        val FULL = LiveStrength(1.0, 1.0)
    }
}

/**
 * [live] is everything that has not [passed], in its own order. [nearest] is the live items whose title
 * could be read, the one closest to a recent play first, and [weak] the tail of it: subjects that are
 * fading. [passed] is nearest first too. [pull] is how much [nearest] may reorder a lane, from 0 to 1.
 * All but [live] are empty when nothing was judged.
 */
internal class LiveSplit<T>(
    val live: List<T>,
    val passed: List<T>,
    val nearest: List<T> = emptyList(),
    val weak: List<T> = emptyList(),
    val pull: Double = 1.0,
) {
    companion object {
        fun <T> allLive(items: List<T>) = LiveSplit(items, emptyList())
    }
}

/**
 * Which subjects the viewer is on now. A subject is live while a title close to it was played
 * recently, and has passed once the viewer moved on, however often it was played before: phone
 * launch videos watched in one week say little about the week after next.
 *
 * Time is counted in days on which something was played, so a viewer who was away comes back to
 * the subjects they left. Below [MIN_PLAYS] plays nothing is judged and everything counts as live.
 */
internal class NeuroLiveInterests(
    plays: List<LivePlay>,
) {
    private val vectors: List<FloatArray>
    private val weights: DoubleArray

    init {
        val days = plays.mapTo(sortedSetOf()) { it.at / DAY_MS }.toList()
        val recent =
            plays
                .map { it to days.size - 1 - days.binarySearch(it.at / DAY_MS) }
                .filter { (_, age) -> age <= MAX_AGE_DAYS }
                .sortedByDescending { (play, _) -> play.at }
                .take(MAX_PLAYS)
        vectors = recent.map { (play, _) -> play.vector }
        weights = DoubleArray(recent.size) { 0.5.pow(recent[it].second / HALF_LIFE_DAYS) }
    }

    /** False while the history is too thin to say what has passed. */
    val ready: Boolean = vectors.size >= MIN_PLAYS

    /** 1 for the subject of a title played on the latest day, falling as its nearest play ages or drifts away. */
    fun liveness(vector: FloatArray): Double {
        var best = -1.0
        for (i in vectors.indices) {
            val score = NeuroTitleVectors.cosine(vector, vectors[i]) * weights[i]
            if (score > best) best = score
        }
        return best
    }

    fun tier(liveness: Double): LiveTier =
        when {
            liveness >= STRONG -> LiveTier.LIVE
            liveness >= FLOOR -> LiveTier.FADING
            else -> LiveTier.PASSED
        }

    /** A title the table cannot read is never held against the video. With part of the strength, the nearer half of it decides. */
    fun isLive(
        vector: FloatArray?,
        strength: LiveStrength = LiveStrength.FULL,
    ): Boolean = !ready || vector == null || strength.passed < HALF || liveness(vector) >= FLOOR

    /**
     * With part of the [strength], that share of each tier is moved down, the cards farthest from
     * any play first, so the page changes in step with what the viewer's opens have shown.
     */
    fun <T> split(
        items: List<T>,
        strength: LiveStrength = LiveStrength.FULL,
        vectorOf: (T) -> FloatArray?,
    ): LiveSplit<T> {
        if (!ready) return LiveSplit.allLive(items)
        val scores = items.map { item -> vectorOf(item)?.let(::liveness) }
        val readable = items.indices.filter { scores[it] != null }.sortedByDescending { scores[it] }
        val tierOf = { index: Int -> tier(scores[index] ?: 1.0) }
        val fadingShare = minOf(strength.fading, strength.passed)
        val held = readable.filter { tierOf(it) == LiveTier.PASSED }.farthest(strength.passed).toSet()
        val weak =
            readable.filter { tierOf(it) == LiveTier.FADING }.farthest(fadingShare).toSet() +
                if (fadingShare > 0.0) readable.filter { tierOf(it) == LiveTier.PASSED && it !in held } else emptyList()
        val nearest = readable.filter { it !in held }
        return LiveSplit(
            live = items.filterIndexed { index, _ -> index !in held },
            passed = readable.filter { it in held }.map(items::get),
            nearest = nearest.map(items::get),
            weak = nearest.filter { it in weak }.map(items::get),
            pull = strength.passed.coerceIn(0.0, 1.0),
        )
    }

    private fun List<Int>.farthest(share: Double): List<Int> = takeLast((size * share.coerceIn(0.0, 1.0)).roundToInt())

    companion object {
        /** Days of play after which a play counts half. Measured flat from 5 to 45 on the owner's marks. */
        const val HALF_LIFE_DAYS = 21.0

        /** Under this the subject has passed. Read off one marked round and held on the other. */
        const val FLOOR = 0.3

        /** From here up the owner's marks stop improving in both marked rounds; between the two a subject is fading. */
        const val STRONG = 0.5

        /** With fewer plays the test dropped far more than it should. */
        const val MIN_PLAYS = 40

        /** A play older than this cannot lift anything over [FLOOR]. */
        const val MAX_AGE_DAYS = 40
        const val MAX_PLAYS = 400
        private const val HALF = 0.5
        private const val DAY_MS = 86_400_000L
    }
}
