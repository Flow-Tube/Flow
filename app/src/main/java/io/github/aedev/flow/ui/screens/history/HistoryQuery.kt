package io.github.aedev.flow.ui.screens.history

import io.github.aedev.flow.data.local.ContinueWatchingRule
import io.github.aedev.flow.data.local.HistoryListQuery
import io.github.aedev.flow.data.local.WatchedThreshold
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import java.time.LocalDate
import java.time.ZoneId

private const val LIKE_ESCAPE = '\\'

/**
 * The History screen's chips and search as the rows to read. Search matches title or channel.
 * [hideWatched] and [watchedThreshold] are the Home settings Continue watching reads, so the
 * Unfinished chip lists what that shelf would.
 */
internal fun historyListQuery(
    filter: HistoryContentFilter,
    shortsEnabled: Boolean,
    year: Int?,
    search: String,
    sort: HistorySort,
    hideWatched: Boolean,
    watchedThreshold: WatchedThreshold,
    zone: ZoneId = ZoneId.systemDefault(),
): HistoryListQuery {
    val any = WatchHistoryDao.ANY
    val (isMusic, isShort, isLocal) =
        when (filter) {
            HistoryContentFilter.All -> Triple(any, if (shortsEnabled) any else 0, 0)
            HistoryContentFilter.Unfinished -> Triple(0, 0, 0)
            HistoryContentFilter.Videos -> Triple(0, 0, 0)
            HistoryContentFilter.Shorts -> Triple(0, 1, 0)
            HistoryContentFilter.Music -> Triple(1, if (shortsEnabled) any else 0, 0)
            HistoryContentFilter.LocalVideos -> Triple(0, any, 1)
            HistoryContentFilter.LocalMusic -> Triple(1, any, 1)
        }
    val trimmed = search.trim()
    return HistoryListQuery(
        isMusic = isMusic,
        isShort = isShort,
        isLocal = isLocal,
        fromTimestamp = year?.let { startOfYear(it, zone) } ?: Long.MIN_VALUE,
        toTimestamp = year?.let { startOfYear(it + 1, zone) } ?: Long.MAX_VALUE,
        pattern = if (trimmed.isEmpty()) "" else "%${trimmed.escapeLike()}%",
        oldestFirst = sort == HistorySort.Oldest,
        unfinished =
            ContinueWatchingRule
                .listedBounds(hideWatched, watchedThreshold)
                .takeIf { filter == HistoryContentFilter.Unfinished },
    )
}

private fun startOfYear(
    year: Int,
    zone: ZoneId,
): Long =
    LocalDate
        .of(year, 1, 1)
        .atStartOfDay(zone)
        .toInstant()
        .toEpochMilli()

private fun String.escapeLike(): String =
    buildString {
        for (char in this@escapeLike) {
            if (char == LIKE_ESCAPE || char == '%' || char == '_') append(LIKE_ESCAPE)
            append(char)
        }
    }
