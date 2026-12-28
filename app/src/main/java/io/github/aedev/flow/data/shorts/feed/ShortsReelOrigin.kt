package io.github.aedev.flow.data.shorts.feed

import io.github.aedev.flow.data.recommendation.ShortsSeedSource

/** Where a reel the pager served came from, for the Shorts log. */
internal data class ShortsReelOrigin(
    val lane: ShortsFeedLane,
    /** The pager's page, counted from 1; 0 for a chain opened by "More like this". */
    val page: Int,
    val slot: Int,
    /** RELATED: the reel its chain was opened from, and why that reel was a seed. */
    val seedId: String? = null,
    val seedKind: ShortsSeedSource? = null,
    val seedPercent: Int? = null,
    /** DISCOVERY: the search that found it. */
    val query: String? = null,
    val evenLanes: Boolean = false,
)
