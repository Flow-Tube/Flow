package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.recommendation.LiveTier

/**
 * The Home cards already counted since the app started, so each is counted once as seen and once as
 * opened however often the screen is rebuilt, and an open is only counted for a card counted as seen.
 */
internal class HomeSeenCards {
    private val seen = HashSet<String>()
    private val opened = HashSet<String>()
    private val tiers = HashMap<String, LiveTier>()

    /** Those of [ids] with a lane that were not seen before, with their lane. */
    @Synchronized
    fun firstSeen(
        ids: Collection<String>,
        laneOf: (String) -> FeedSource?,
    ): List<Pair<String, FeedSource>> = ids.mapNotNull { id -> laneOf(id)?.takeIf { seen.add(id) }?.let { id to it } }

    /** Keeps the tier each card was counted under, so its open is counted under the same one. */
    @Synchronized
    fun keepTiers(found: Map<String, LiveTier>) {
        tiers += found
    }

    @Synchronized
    fun firstOpen(id: String): Boolean = id in seen && opened.add(id)

    @Synchronized
    fun tierOf(id: String): LiveTier? = tiers[id]
}
