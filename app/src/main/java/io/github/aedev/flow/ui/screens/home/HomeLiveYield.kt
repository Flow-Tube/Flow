package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.recommendation.LiveStrength
import io.github.aedev.flow.data.recommendation.LiveTier
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * How many subscription and search cards of each [LiveTier] the viewer saw on Home and how many of
 * them they opened. A tier's counts shrink together once it passes [MEMORY_CARDS].
 */
internal data class HomeLiveYield(
    val shown: Map<LiveTier, Double> = emptyMap(),
    val opened: Map<LiveTier, Double> = emptyMap(),
) {
    fun plusShown(counts: Map<LiveTier, Int>): HomeLiveYield {
        val nextShown = shown.toMutableMap()
        val nextOpened = opened.toMutableMap()
        counts.forEach { (tier, count) ->
            if (count <= 0) return@forEach
            val total = (nextShown[tier] ?: 0.0) + count
            val keep = if (total > MEMORY_CARDS) MEMORY_CARDS / total else 1.0
            nextShown[tier] = total * keep
            nextOpened[tier] = (nextOpened[tier] ?: 0.0) * keep
        }
        return HomeLiveYield(nextShown, nextOpened)
    }

    fun plusOpened(tier: LiveTier): HomeLiveYield = copy(opened = opened + (tier to (opened[tier] ?: 0.0) + 1.0))

    /**
     * How far each tier may be moved down. A tier is moved down only by as much as the counts prove
     * the viewer opens it less than live cards: the highest open rate the counts still allow for it
     * ([CAUTION] standard errors up) is set against the live rate, and a tier opened as often as live
     * cards, or one the viewer has not seen enough of, stays where it is. At [FULL_AT] of the live
     * rate or less it is moved down all the way.
     */
    fun strength(): LiveStrength {
        val liveOpened = opened[LiveTier.LIVE] ?: 0.0
        if (liveOpened < MIN_LIVE_OPENED) return LiveStrength.NONE
        val liveRate = (liveOpened + HALF_OPEN) / ((shown[LiveTier.LIVE] ?: 0.0) + 1.0)

        fun held(tier: LiveTier): Double {
            val seen = shown[tier] ?: 0.0
            if (seen <= 0.0) return 0.0
            val tierOpened = opened[tier] ?: 0.0
            val ratio = (tierOpened + HALF_OPEN) / (seen + 1.0) / liveRate
            val atMost = ratio * exp(CAUTION * sqrt(1.0 / (tierOpened + HALF_OPEN) + 1.0 / (liveOpened + HALF_OPEN)))
            return ((1.0 - atMost) / (1.0 - FULL_AT)).coerceIn(0.0, 1.0)
        }
        val passed = held(LiveTier.PASSED)
        return LiveStrength(passed = passed, fading = minOf(held(LiveTier.FADING), passed))
    }

    companion object {
        const val MEMORY_CARDS = 1_000.0
        const val MIN_LIVE_OPENED = 5.0

        /** One-sided 95 %: simulated viewers with no preference were held at half strength in 0.2 % of visits. */
        const val CAUTION = 1.64
        const val FULL_AT = 0.5
        private const val HALF_OPEN = 0.5
    }
}
