package io.github.aedev.flow.ui.screens.home

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow

/**
 * How many cards of each quota lane Home showed and how many of them the viewer opened. A lane's
 * counts shrink together once it passes [MEMORY_CARDS], so the rate follows what the viewer opens
 * now, not what they opened last year.
 */
internal data class HomeLaneYield(
    val shown: Map<FeedSource, Double> = emptyMap(),
    val opened: Map<FeedSource, Double> = emptyMap(),
) {
    fun plusShown(counts: Map<FeedSource, Int>): HomeLaneYield {
        val nextShown = shown.toMutableMap()
        val nextOpened = opened.toMutableMap()
        counts.forEach { (lane, count) ->
            if (lane !in LANES || count <= 0) return@forEach
            val total = (nextShown[lane] ?: 0.0) + count
            val keep = if (total > MEMORY_CARDS) MEMORY_CARDS / total else 1.0
            nextShown[lane] = total * keep
            nextOpened[lane] = (nextOpened[lane] ?: 0.0) * keep
        }
        return HomeLaneYield(nextShown, nextOpened)
    }

    fun plusOpened(lane: FeedSource): HomeLaneYield =
        if (lane in LANES) copy(opened = opened + (lane to (opened[lane] ?: 0.0) + 1.0)) else this

    /**
     * Neutral until the counts can carry a difference. After that a lane opened more often than the
     * feed as a whole gets more of the page, by the square of how much more, and each lane's rate
     * is first pulled toward the overall one by [PRIOR_CARDS] imagined cards. A lane shown fewer
     * than [MIN_LANE_SHOWN] cards keeps its share, so a few lucky opens cannot swing the page.
     */
    fun mix(): HomeLaneMix {
        val totalShown = LANES.sumOf { shown[it] ?: 0.0 }
        val totalOpened = LANES.sumOf { opened[it] ?: 0.0 }
        if (totalShown < MIN_SHOWN || totalOpened < MIN_OPENED) return HomeLaneMix.NEUTRAL
        val overall = totalOpened / totalShown
        return HomeLaneMix(
            LANES.associateWith { lane ->
                val seen = shown[lane] ?: 0.0
                if (seen < MIN_LANE_SHOWN) return@associateWith 1.0
                val rate = ((opened[lane] ?: 0.0) + PRIOR_CARDS * overall) / (seen + PRIOR_CARDS)
                (rate / overall).pow(SHARPNESS).coerceIn(HomeLaneMix.MIN_SHARE, HomeLaneMix.MAX_SHARE)
            },
        )
    }

    companion object {
        /** The lanes that trade slots. Channel memory and neighbours keep the quotas they have. */
        val LANES = listOf(FeedSource.SUBS, FeedSource.RELATED, FeedSource.DISCOVERY)

        const val MEMORY_CARDS = 600.0
        const val MIN_SHOWN = 200.0
        const val MIN_OPENED = 12.0
        const val MIN_LANE_SHOWN = 60.0
        const val PRIOR_CARDS = 100.0
        const val SHARPNESS = 2.0
    }
}

/** What each quota lane's share of the first page is multiplied by; see [HomeLaneYield.mix]. */
internal data class HomeLaneMix(
    val shares: Map<FeedSource, Double> = emptyMap(),
) {
    private fun share(lane: FeedSource) = shares[lane] ?: 1.0

    /**
     * [defaults] with the three quota lanes' slots moved between them. The total stays the same and
     * no lane falls under [MIN_SHARE] of what it had, so subscriptions and discovery never leave Home.
     */
    fun quotas(defaults: Map<FeedSource, Int>): Map<FeedSource, Int> {
        val lanes = HomeLaneYield.LANES.filter { (defaults[it] ?: 0) > 0 }
        if (lanes.size < 2 || lanes.all { share(it) == 1.0 }) return defaults
        val total = lanes.sumOf { defaults.getValue(it) }
        val floors = lanes.associateWith { ceil(defaults.getValue(it) * MIN_SHARE).toInt() }
        val wanted = lanes.associateWith { defaults.getValue(it) * share(it) }

        val held = mutableMapOf<FeedSource, Double>()
        var open = lanes
        while (open.isNotEmpty()) {
            val left = total - held.values.sum()
            val scale = left / open.sumOf { wanted.getValue(it) }
            val under = open.filter { wanted.getValue(it) * scale < floors.getValue(it) }
            if (under.isEmpty()) {
                open.forEach { held[it] = wanted.getValue(it) * scale }
                break
            }
            under.forEach { held[it] = floors.getValue(it).toDouble() }
            open = open - under.toSet()
        }

        val whole = held.mapValues { floor(it.value + ROUNDING_SLACK).toInt() }.toMutableMap()
        lanes
            .sortedByDescending { held.getValue(it) - whole.getValue(it) }
            .take(total - whole.values.sum())
            .forEach { whole[it] = whole.getValue(it) + 1 }
        return defaults + whole
    }

    /**
     * A lane given a larger share brings up to twice [base] candidates to the blend: after the
     * one-per-channel rule a lane cut to its quota could not fill it.
     */
    fun limit(
        lane: FeedSource,
        base: Int,
    ): Int = if (share(lane) > 1.0) ceil(base * MAX_SHARE).toInt() else base

    /**
     * The first round's [searches] and related [seeds], the same number of fetches in all, moved
     * toward the lane opened more: a larger share of the page needs more candidates to fill it.
     */
    fun fetches(
        searches: Int,
        seeds: Int,
    ): Pair<Int, Int> {
        val moved = quotas(mapOf(FeedSource.DISCOVERY to searches, FeedSource.RELATED to seeds))
        return moved.getValue(FeedSource.DISCOVERY) to moved.getValue(FeedSource.RELATED)
    }

    /** [order] with the lanes the viewer opens most first, for the slots another lane could not fill. */
    fun fillOrder(order: List<FeedSource>): List<FeedSource> = order.sortedByDescending { share(it) }

    companion object {
        val NEUTRAL = HomeLaneMix()
        const val MIN_SHARE = 0.5
        const val MAX_SHARE = 2.0
        private const val ROUNDING_SLACK = 1e-9
    }
}
