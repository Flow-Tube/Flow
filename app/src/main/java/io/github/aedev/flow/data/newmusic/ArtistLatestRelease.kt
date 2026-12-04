package io.github.aedev.flow.data.newmusic

import io.github.aedev.flow.innertube.models.AlbumItem

private const val LATEST_RELEASE_MAX_AGE_YEARS = 1

/**
 * The artist's newest release with whether it came from the singles shelf, or null when nothing is
 * from this year or last. Each shelf lists newest first, so its first item of a year is the latest of
 * that year; on a tie between shelves the album wins, being the bigger release.
 */
internal fun latestRelease(
    albums: List<AlbumItem>,
    singles: List<AlbumItem>,
    currentYear: Int,
): Pair<AlbumItem, Boolean>? =
    (albums.map { it to false } + singles.map { it to true })
        .filter { (item, _) -> item.year != null && item.year >= currentYear - LATEST_RELEASE_MAX_AGE_YEARS }
        .maxByOrNull { (item, _) -> item.year ?: 0 }
