package io.github.aedev.flow.data.local

import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity

internal const val HISTORY_PAGE_SIZE = 500
internal const val PROGRESS_PAGE_SIZE = 2_000

/**
 * Hands every row to [onPage] newest first, one keyset page at a time, until [onPage] returns false.
 * Only one page is held at once, so a caller that keeps less than every row never holds the table.
 */
internal suspend fun <T> forEachPage(
    pageSize: Int,
    readPage: suspend (beforeTimestamp: Long, afterVideoId: String, limit: Int) -> List<T>,
    timestamp: (T) -> Long,
    videoId: (T) -> String,
    onPage: (List<T>) -> Boolean,
) {
    var beforeTimestamp = Long.MAX_VALUE
    var afterVideoId = ""
    while (true) {
        val page = readPage(beforeTimestamp, afterVideoId, pageSize)
        if (!onPage(page) || page.size < pageSize) return
        val last = page.last()
        beforeTimestamp = timestamp(last)
        afterVideoId = videoId(last)
    }
}

/**
 * Reads up to [maxRows] rows newest first. A row that moves between two pages is kept once: the
 * table can change mid-read, and the next invalidation reads it again anyway.
 */
internal suspend fun <T> readAllPages(
    pageSize: Int,
    readPage: suspend (beforeTimestamp: Long, afterVideoId: String, limit: Int) -> List<T>,
    timestamp: (T) -> Long,
    videoId: (T) -> String,
    maxRows: Int = Int.MAX_VALUE,
): List<T> {
    val rows = ArrayList<T>()
    val seen = HashSet<String>()
    forEachPage(pageSize, readPage, timestamp, videoId) { page ->
        page.filterTo(rows) { seen.add(videoId(it)) }
        rows.size < maxRows
    }
    return if (rows.size > maxRows) rows.subList(0, maxRows).toList() else rows
}

internal suspend fun WatchHistoryDao.readHistory(
    isMusic: Int = WatchHistoryDao.ANY,
    isLocal: Int = WatchHistoryDao.ANY,
    maxRows: Int = Int.MAX_VALUE,
): List<WatchHistoryEntity> =
    readAllPages(
        pageSize = HISTORY_PAGE_SIZE,
        readPage = { before, after, limit -> getHistoryPage(isMusic, isLocal, before, after, limit) },
        timestamp = { it.timestamp },
        videoId = { it.videoId },
        maxRows = maxRows,
    )

/** Every progress row, a page at a time; a row that moves between two pages may come twice. */
internal suspend fun WatchHistoryDao.forEachProgressPage(onPage: (List<WatchProgress>) -> Unit) =
    forEachPage(
        pageSize = PROGRESS_PAGE_SIZE,
        readPage = { before, after, limit -> getProgressPage(WatchHistoryDao.ANY, WatchHistoryDao.ANY, before, after, limit) },
        timestamp = { it.timestamp },
        videoId = { it.videoId },
    ) { page ->
        onPage(page)
        true
    }
