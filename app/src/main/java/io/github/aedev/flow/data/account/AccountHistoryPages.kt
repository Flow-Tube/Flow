package io.github.aedev.flow.data.account

import io.github.aedev.flow.data.local.HistoryCursor
import io.github.aedev.flow.data.local.HistoryListQuery
import io.github.aedev.flow.data.local.HistoryPageReader
import io.github.aedev.flow.data.local.UnfinishedBounds
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.local.toEntity
import java.time.LocalDate
import java.time.ZoneId

private val NewestFirst = compareByDescending<WatchHistoryEntity> { it.timestamp }.thenBy { it.videoId }

/**
 * The account's watches Flow does not have, newest first. [readTo] is the end of the oldest day read so far: a page
 * that reaches below it needs the account's next one. Null once the account has no more.
 */
internal data class AccountHistoryRows(
    val rows: List<WatchHistoryEntity> = emptyList(),
    val readTo: Long? = null,
) {
    val ids: Set<String> = rows.mapTo(HashSet()) { it.videoId }
}

/** Places [read] among Flow's watches as [withAccountHistory] does; [shared] are Flow's own entries of its videos. */
internal fun accountHistoryRows(
    shared: List<VideoHistoryEntry>,
    read: AccountListRead,
    nowMs: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): AccountHistoryRows {
    val known = shared.mapTo(HashSet()) { it.videoId }
    val rows =
        withAccountHistory(shared, read.videos, nowMs, read.days, zone, read.positions)
            .filterNot { it.videoId in known }
            .map(VideoHistoryEntry::toEntity)
            .sortedWith(NewestFirst)
    val lastDay = read.videos.asReversed().firstNotNullOfOrNull { read.days[it.id] }
    val readTo = lastDay?.endMillis(zone) ?: rows.lastOrNull()?.timestamp ?: Long.MAX_VALUE
    return AccountHistoryRows(rows, readTo.takeIf { read.hasMore })
}

/**
 * This reader's pages with the account's rows that match [query] in their places. A row that has reached Flow's history
 * since, as [inFlow] says, is left out. [onNeedMore] fires when a page goes past what was read of the account.
 */
internal fun HistoryPageReader.withAccount(
    account: AccountHistoryRows,
    query: HistoryListQuery,
    inFlow: suspend (List<String>) -> Set<String>,
    onNeedMore: () -> Unit,
): HistoryPageReader {
    val matching = account.rows.filter(query::matches)
    return HistoryPageReader { cursor, inclusive, older, limit ->
        val own = read(cursor, inclusive, older, limit)
        val candidates = matching.from(cursor, inclusive, older, limit)
        val taken = if (candidates.isEmpty()) emptySet() else inFlow(candidates.map { it.videoId })
        val page =
            (own + candidates.filterNot { it.videoId in taken })
                .sortedWith(if (older) NewestFirst else NewestFirst.reversed())
                .take(limit)
        val reached = if (page.size < limit) Long.MIN_VALUE else page.last().timestamp
        if (older && account.readTo != null && reached < account.readTo) onNeedMore()
        page
    }
}

private fun List<WatchHistoryEntity>.from(
    cursor: HistoryCursor,
    inclusive: Boolean,
    older: Boolean,
    limit: Int,
): List<WatchHistoryEntity> {
    fun WatchHistoryEntity.place(): Int = cursor.timestamp.compareTo(timestamp).takeIf { it != 0 } ?: videoId.compareTo(cursor.videoId)

    return if (older) {
        asSequence().filter { it.place() > 0 || (inclusive && it.place() == 0) }.take(limit).toList()
    } else {
        asReversed()
            .asSequence()
            .filter { it.place() < 0 || (inclusive && it.place() == 0) }
            .take(limit)
            .toList()
    }
}

/** The rows [WatchHistoryDao.getHistoryListOlder] would list for this query. */
private fun HistoryListQuery.matches(row: WatchHistoryEntity): Boolean =
    (isMusic < 0 || (isMusic == 1) == row.isMusic) &&
        (isShort < 0 || (isShort == 1) == row.isShort) &&
        (isLocal == 1) == row.isLocal &&
        row.timestamp >= fromTimestamp &&
        row.timestamp < toTimestamp &&
        (
            pattern.isEmpty() || row.title.contains(searchedText(), ignoreCase = true) ||
                row.channelName.contains(searchedText(), ignoreCase = true)
        ) &&
        unfinished?.lists(row) != false

/** [HistoryListQuery.pattern] back as plain text, without its LIKE wildcards and escapes. */
private fun HistoryListQuery.searchedText(): String = pattern.removeSurrounding("%").replace(Regex("""\\(.)"""), "$1")

private fun UnfinishedBounds.lists(row: WatchHistoryEntity): Boolean {
    if (row.isShort || row.duration <= 0 || row.position * 100 < row.duration * startedPercent) return false
    return if (hideWatched) {
        !(row.position * 100 >= row.duration * finishedPercent && row.duration - row.position <= finishedRemainingMs)
    } else {
        row.position * 100 <= row.duration * finishedPercent
    }
}

private fun LocalDate.endMillis(zone: ZoneId): Long = plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
