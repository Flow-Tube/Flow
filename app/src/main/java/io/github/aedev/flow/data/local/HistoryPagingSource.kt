package io.github.aedev.flow.data.local

import androidx.paging.PagingSource
import androidx.paging.PagingState
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity

/** A row's place in the History list: newest first, ties by video id. */
internal data class HistoryCursor(
    val timestamp: Long,
    val videoId: String,
)

/**
 * What the History screen lists. [isMusic] and [isShort] take 0, 1 or [WatchHistoryDao.ANY].
 * [unfinished] keeps only the videos Continue watching would list.
 */
internal data class HistoryListQuery(
    val isMusic: Int,
    val isShort: Int,
    val isLocal: Int,
    val fromTimestamp: Long = Long.MIN_VALUE,
    val toTimestamp: Long = Long.MAX_VALUE,
    val pattern: String = "",
    val oldestFirst: Boolean = false,
    val unfinished: UnfinishedBounds? = null,
)

/**
 * One read for [HistoryPagingSource]. [older] reads the rows after [cursor] in newest-first order;
 * otherwise the rows before it, nearest first. [inclusive] keeps the row at [cursor].
 */
internal fun interface HistoryPageReader {
    suspend fun read(
        cursor: HistoryCursor,
        inclusive: Boolean,
        older: Boolean,
        limit: Int,
    ): List<WatchHistoryEntity>
}

internal fun WatchHistoryDao.historyPageReader(query: HistoryListQuery): HistoryPageReader {
    val unfinished = query.unfinished ?: NoUnfinishedBounds
    return HistoryPageReader { cursor, inclusive, older, limit ->
        if (older) {
            getHistoryListOlder(
                query.isMusic,
                query.isShort,
                query.isLocal,
                query.fromTimestamp,
                query.toTimestamp,
                query.pattern,
                query.unfinished != null,
                unfinished.startedPercent,
                unfinished.hideWatched,
                unfinished.finishedPercent,
                unfinished.finishedRemainingMs,
                cursor.timestamp,
                cursor.videoId,
                inclusive,
                limit,
            )
        } else {
            getHistoryListNewer(
                query.isMusic,
                query.isShort,
                query.isLocal,
                query.fromTimestamp,
                query.toTimestamp,
                query.pattern,
                query.unfinished != null,
                unfinished.startedPercent,
                unfinished.hideWatched,
                unfinished.finishedPercent,
                unfinished.finishedRemainingMs,
                cursor.timestamp,
                cursor.videoId,
                inclusive,
                limit,
            )
        }
    }
}

private val NoUnfinishedBounds =
    UnfinishedBounds(startedPercent = 0f, hideWatched = false, finishedPercent = 0f, finishedRemainingMs = 0L)

/**
 * The History list a page at a time (#2836), so the screen never holds the whole table. Keys are
 * keyset cursors read from the raw rows, so [present] may drop rows without breaking the paging.
 * A refresh starts half a load above where the viewer is, and pages load both ways from there. Near the top it starts at
 * the top itself, so rows that are new there come with it instead of dropping in a page later.
 */
internal class HistoryPagingSource<T : Any>(
    private val oldestFirst: Boolean,
    private val reader: HistoryPageReader,
    private val cursorOf: (T) -> HistoryCursor,
    private val present: suspend (List<WatchHistoryEntity>) -> List<T>,
) : PagingSource<HistoryCursor, T>() {
    override val jumpingSupported: Boolean = false

    override fun getRefreshKey(state: PagingState<HistoryCursor, T>): HistoryCursor? {
        val anchor = state.anchorPosition ?: return null
        val from = anchor - state.config.initialLoadSize / 2
        if (from <= 0 && state.pages.firstOrNull()?.prevKey == null) return null
        return state.closestItemToPosition(from.coerceAtLeast(0))?.let(cursorOf)
    }

    override suspend fun load(params: LoadParams<HistoryCursor>): LoadResult<HistoryCursor, T> {
        val towardOlder = !oldestFirst
        val key = params.key
        val limit = params.loadSize
        return when (params) {
            is LoadParams.Refresh -> {
                val rows = reader.read(key ?: start(), inclusive = key != null, older = towardOlder, limit = limit)
                LoadResult.Page(
                    data = present(rows),
                    prevKey = if (key == null) null else rows.firstOrNull()?.cursor() ?: key,
                    nextKey = rows.nextKey(limit),
                )
            }

            is LoadParams.Append -> {
                val rows = reader.read(requireNotNull(key), inclusive = false, older = towardOlder, limit = limit)
                LoadResult.Page(data = present(rows), prevKey = null, nextKey = rows.nextKey(limit))
            }

            is LoadParams.Prepend -> {
                val rows = reader.read(requireNotNull(key), inclusive = false, older = !towardOlder, limit = limit).asReversed()
                LoadResult.Page(
                    data = present(rows),
                    prevKey = if (rows.size < limit) null else rows.first().cursor(),
                    nextKey = null,
                )
            }
        }
    }

    private fun start() = if (oldestFirst) HistoryCursor(Long.MIN_VALUE, "") else HistoryCursor(Long.MAX_VALUE, "")

    private fun List<WatchHistoryEntity>.nextKey(limit: Int) = if (size < limit) null else last().cursor()

    private fun WatchHistoryEntity.cursor() = HistoryCursor(timestamp, videoId)
}
