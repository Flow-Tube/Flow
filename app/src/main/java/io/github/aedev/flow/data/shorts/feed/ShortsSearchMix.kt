package io.github.aedev.flow.data.shorts.feed

import io.github.aedev.flow.data.model.ShortVideo

/**
 * The first [perSearch] reels of each search, taken in turn. One search brings about forty reels on one
 * subject, so all of them would keep the lane on the same two or three subjects for many pages.
 */
internal fun mixShortsSearches(
    searches: List<List<ShortVideo>>,
    perSearch: Int = REELS_PER_SEARCH,
): List<ShortVideo> = (0 until perSearch).flatMap { place -> searches.mapNotNull { it.getOrNull(place) } }

private const val REELS_PER_SEARCH = 4
