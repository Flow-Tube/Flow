package io.github.aedev.flow.data.local.dao

import androidx.room.*
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    // ── Writes ──────────────────────────────────────────────────────────────

    /** Save / update a single entry (e.g. real-time playback position). */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchHistoryEntity)

    /**
     * Bulk insert many entries at once.
     * Uses IGNORE so that actual watch-progress records already in the DB are
     * never overwritten by imported stubs.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entries: List<WatchHistoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<WatchHistoryEntity>)

    @Query("SELECT MIN(timestamp) FROM watch_history")
    suspend fun oldestTimestamp(): Long?

    @Query("DELETE FROM watch_history WHERE videoId = :videoId")
    suspend fun deleteEntry(videoId: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()

    /** Deletes the rows for [videoIds] that were never played in Flow: no position and no duration. */
    @Query("DELETE FROM watch_history WHERE videoId IN (:videoIds) AND position = 0 AND duration = 0")
    suspend fun deleteUnplayed(videoIds: List<String>): Int

    @Query("DELETE FROM watch_history WHERE isShort = 1")
    suspend fun clearShorts()

    // ── Reads ────────────────────────────────────────────────────────────────

    @Query("SELECT * FROM watch_history WHERE isShort = 0 AND isLocal = 0 ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentLibraryHistory(limit: Int): Flow<List<WatchHistoryEntity>>

    /**
     * One keyset page, newest first. [isMusic] and [isLocal] take 0 or 1, or [ANY]. Whole-table reads
     * go through these pages: a single cursor over a long history outgrows its CursorWindow and
     * fails on the refill (#1054).
     */
    @Query(
        """
        SELECT * FROM watch_history
        WHERE (:isMusic < 0 OR isMusic = :isMusic)
        AND (:isLocal < 0 OR isLocal = :isLocal)
        AND (timestamp < :beforeTimestamp OR (timestamp = :beforeTimestamp AND videoId > :afterVideoId))
        ORDER BY timestamp DESC, videoId ASC
        LIMIT :limit
    """,
    )
    suspend fun getHistoryPage(
        isMusic: Int,
        isLocal: Int,
        beforeTimestamp: Long,
        afterVideoId: String,
        limit: Int,
    ): List<WatchHistoryEntity>

    /** [getHistoryPage] with only what watched and progress checks read. */
    @Query(
        """
        SELECT videoId, position, duration, timestamp, isMusic, isLocal, isShort FROM watch_history
        WHERE (:isMusic < 0 OR isMusic = :isMusic)
        AND (:isLocal < 0 OR isLocal = :isLocal)
        AND (timestamp < :beforeTimestamp OR (timestamp = :beforeTimestamp AND videoId > :afterVideoId))
        ORDER BY timestamp DESC, videoId ASC
        LIMIT :limit
    """,
    )
    suspend fun getProgressPage(
        isMusic: Int,
        isLocal: Int,
        beforeTimestamp: Long,
        afterVideoId: String,
        limit: Int,
    ): List<WatchProgress>

    /**
     * One page of the History screen's list, in newest-first order after [timestamp] and [videoId]
     * ([inclusive] keeps that row). [isMusic] and [isShort] take 0, 1 or [ANY]; [pattern] is a LIKE
     * pattern escaped with a backslash, or empty for no search. [unfinished] applies
     * [io.github.aedev.flow.data.local.UnfinishedBounds], the Continue watching rule.
     */
    @Query(
        """
        SELECT * FROM watch_history
        WHERE (:isMusic < 0 OR isMusic = :isMusic)
        AND (:isShort < 0 OR isShort = :isShort)
        AND isLocal = :isLocal
        AND timestamp >= :fromTimestamp AND timestamp < :toTimestamp
        AND (:pattern = '' OR title LIKE :pattern ESCAPE '\' OR channelName LIKE :pattern ESCAPE '\')
        AND (NOT :unfinished OR (isShort = 0 AND duration > 0 AND position * 100 >= duration * :startedPercent
            AND CASE WHEN :hideWatched
                THEN NOT (position * 100 >= duration * :finishedPercent AND duration - position <= :finishedRemainingMs)
                ELSE position * 100 <= duration * :finishedPercent END))
        AND (timestamp < :timestamp OR (timestamp = :timestamp AND (videoId > :videoId OR (:inclusive AND videoId = :videoId))))
        ORDER BY timestamp DESC, videoId ASC
        LIMIT :limit
    """,
    )
    suspend fun getHistoryListOlder(
        isMusic: Int,
        isShort: Int,
        isLocal: Int,
        fromTimestamp: Long,
        toTimestamp: Long,
        pattern: String,
        unfinished: Boolean,
        startedPercent: Float,
        hideWatched: Boolean,
        finishedPercent: Float,
        finishedRemainingMs: Long,
        timestamp: Long,
        videoId: String,
        inclusive: Boolean,
        limit: Int,
    ): List<WatchHistoryEntity>

    /** [getHistoryListOlder] the other way: the rows before that point in newest-first order, nearest first. */
    @Query(
        """
        SELECT * FROM watch_history
        WHERE (:isMusic < 0 OR isMusic = :isMusic)
        AND (:isShort < 0 OR isShort = :isShort)
        AND isLocal = :isLocal
        AND timestamp >= :fromTimestamp AND timestamp < :toTimestamp
        AND (:pattern = '' OR title LIKE :pattern ESCAPE '\' OR channelName LIKE :pattern ESCAPE '\')
        AND (NOT :unfinished OR (isShort = 0 AND duration > 0 AND position * 100 >= duration * :startedPercent
            AND CASE WHEN :hideWatched
                THEN NOT (position * 100 >= duration * :finishedPercent AND duration - position <= :finishedRemainingMs)
                ELSE position * 100 <= duration * :finishedPercent END))
        AND (timestamp > :timestamp OR (timestamp = :timestamp AND (videoId < :videoId OR (:inclusive AND videoId = :videoId))))
        ORDER BY timestamp ASC, videoId DESC
        LIMIT :limit
    """,
    )
    suspend fun getHistoryListNewer(
        isMusic: Int,
        isShort: Int,
        isLocal: Int,
        fromTimestamp: Long,
        toTimestamp: Long,
        pattern: String,
        unfinished: Boolean,
        startedPercent: Float,
        hideWatched: Boolean,
        finishedPercent: Float,
        finishedRemainingMs: Long,
        timestamp: Long,
        videoId: String,
        inclusive: Boolean,
        limit: Int,
    ): List<WatchHistoryEntity>

    /** Every year, in the device's time zone, that has a history row, newest first. */
    @Query(
        "SELECT DISTINCT CAST(strftime('%Y', timestamp / 1000, 'unixepoch', 'localtime') AS INTEGER) AS year " +
            "FROM watch_history ORDER BY year DESC",
    )
    fun observeHistoryYears(): Flow<List<Int>>

    @Query("SELECT EXISTS(SELECT 1 FROM watch_history WHERE isShort = 1)")
    fun observeHasShorts(): Flow<Boolean>

    @Query(
        "SELECT * FROM watch_history WHERE isMusic = 0 AND isLocal = 0 AND (:includeShorts OR isShort = 0) " +
            "ORDER BY timestamp DESC LIMIT :limit",
    )
    suspend fun getRecentVideoHistory(
        limit: Int,
        includeShorts: Boolean,
    ): List<WatchHistoryEntity>

    @Query(
        "SELECT * FROM watch_history WHERE isMusic = 0 AND isLocal = 0 AND isShort = 0 AND duration > 0 " +
            "ORDER BY timestamp DESC LIMIT :limit",
    )
    suspend fun getRecentTimedVideoHistory(limit: Int): List<WatchHistoryEntity>

    @Query(
        "SELECT * FROM watch_history WHERE isMusic = 0 AND isLocal = 0 AND isShort = 1 " +
            "ORDER BY timestamp DESC, videoId ASC LIMIT :limit",
    )
    suspend fun getRecentShorts(limit: Int): List<WatchHistoryEntity>

    @Query("SELECT * FROM watch_history WHERE isMusic = 0 AND isLocal = 0 AND isShort = 1 AND videoId IN (:videoIds)")
    suspend fun getShortEntries(videoIds: List<String>): List<WatchHistoryEntity>

    @Query("SELECT videoId, position, duration, timestamp, isMusic, isLocal, isShort FROM watch_history WHERE timestamp >= :sinceMs")
    suspend fun getProgressSince(sinceMs: Long): List<WatchProgress>

    @Query("SELECT * FROM watch_history WHERE videoId = :videoId")
    fun getEntry(videoId: String): Flow<WatchHistoryEntity?>

    @Query("SELECT channelId, COUNT(*) AS watched FROM watch_history WHERE isLocal = 0 AND channelId != '' GROUP BY channelId")
    suspend fun watchedCountByChannel(): List<ChannelWatchCount>

    /** Only touches a row that already exists, so a finished video keeps its title and timestamp. */
    @Query("UPDATE watch_history SET position = :durationMs, duration = :durationMs WHERE videoId = :videoId")
    suspend fun markCompleted(
        videoId: String,
        durationMs: Long,
    )

    /** Moves only the saved place; 0 means [videoId] has no row yet. */
    @Query("UPDATE watch_history SET position = :position, duration = :duration WHERE videoId = :videoId")
    suspend fun updateProgress(
        videoId: String,
        position: Long,
        duration: Long,
    ): Int

    /**
     * Drops saved progress without deleting the history row, so the card no longer reads as watched. An
     * imported row has no duration either; 1 ms keeps it from reading as imported, so it stops counting too.
     */
    @Query("UPDATE watch_history SET position = 0, duration = CASE WHEN duration = 0 THEN 1 ELSE duration END WHERE videoId = :videoId")
    suspend fun clearProgress(videoId: String)

    @Query("SELECT position FROM watch_history WHERE videoId = :videoId")
    suspend fun getPosition(videoId: String): Long?

    @Query("SELECT duration FROM watch_history WHERE videoId = :videoId")
    suspend fun getDuration(videoId: String): Long?

    @Query("SELECT COUNT(*) FROM watch_history")
    fun getCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM watch_history WHERE isMusic = 0 AND isLocal = 0")
    fun getVideoCount(): Flow<Int>

    /** Every channel with a video in history, seeding the recap ledger so they never count as new. */
    @Query("SELECT DISTINCT channelId FROM watch_history WHERE isMusic = 0 AND isLocal = 0 AND channelId != ''")
    suspend fun getWatchedChannelIds(): List<String>

    /** Distinct videos per channel, the only per-channel count history can honestly give. */
    @Query(
        "SELECT channelId, MAX(channelName) AS channelName, COUNT(*) AS videos FROM watch_history " +
            "WHERE isMusic = 0 AND isLocal = 0 AND channelId != '' GROUP BY channelId ORDER BY videos DESC LIMIT :limit",
    )
    suspend fun getChannelVideoCounts(limit: Int): List<ChannelVideoCount>

    /** Counts exactly the rows [getRecentLibraryHistory] draws from, for the Library section row. */
    @Query("SELECT COUNT(*) FROM watch_history WHERE isShort = 0 AND isLocal = 0")
    fun getLibraryHistoryCount(): Flow<Int>

    /**
     * Returns video IDs that the user has already watched (position > 0 OR appeared in history).
     * Used to filter watched shorts from the subscription shelf. Local files are excluded so the
     * recommendation/feed engine never learns from them.
     */
    @Query("SELECT videoId FROM watch_history WHERE isMusic = 0 AND isLocal = 0")
    suspend fun getAllWatchedVideoIds(): List<String>

    /** Every Short with progress; which of them count as watched is [WatchedThreshold.isWatched]'s call. */
    @Query(
        "SELECT videoId, position, duration, timestamp, isMusic, isLocal, isShort FROM watch_history " +
            "WHERE isMusic = 0 AND isLocal = 0 AND isShort = 1 AND position > 0 AND duration > 0",
    )
    suspend fun readShortProgress(): List<WatchProgress>

    @Query("SELECT videoId, position, duration, timestamp, isMusic, isLocal, isShort FROM watch_history WHERE videoId = :videoId")
    suspend fun getProgress(videoId: String): WatchProgress?

    /** [getProgress] for several rows of any kind; an id with no row is simply absent. */
    @Query(
        "SELECT videoId, position, duration, timestamp, isMusic, isLocal, isShort FROM watch_history " +
            "WHERE videoId IN (:videoIds)",
    )
    suspend fun getProgressRows(videoIds: List<String>): List<WatchProgress>

    @Query(
        "SELECT COUNT(*) AS rowCount, COALESCE(SUM(position), 0) AS positionSum, COALESCE(SUM(duration), 0) AS durationSum, " +
            "COALESCE(SUM(timestamp), 0) AS timestampSum, " +
            "COALESCE(SUM(isMusic + 2 * isLocal + 4 * isShort), 0) AS flagSum FROM watch_history",
    )
    suspend fun progressFingerprint(): WatchProgressFingerprint

    @Query("SELECT * FROM watch_history WHERE videoId IN (:videoIds)")
    suspend fun getEntries(videoIds: List<String>): List<WatchHistoryEntity>

    /**
     * One page of the rows linked sync sends, in [WatchHistoryEntity.videoId] order after [afterVideoId]: a row
     * that changes while sync reads keeps its place, so none is skipped or read twice.
     */
    @Query("SELECT * FROM watch_history WHERE isLocal = 0 AND videoId > :afterVideoId ORDER BY videoId LIMIT :limit")
    suspend fun getSyncPage(
        afterVideoId: String,
        limit: Int,
    ): List<WatchHistoryEntity>

    /** [getSyncPage] with only the ids. */
    @Query("SELECT videoId FROM watch_history WHERE isLocal = 0 AND videoId > :afterVideoId ORDER BY videoId LIMIT :limit")
    suspend fun getSyncKeyPage(
        afterVideoId: String,
        limit: Int,
    ): List<String>

    /** Progress for just [videoIds], so a search page asks about its own results and nothing else. */
    @Query(
        "SELECT videoId, position, duration, timestamp, isMusic, isLocal, isShort FROM watch_history " +
            "WHERE isMusic = 0 AND isLocal = 0 AND videoId IN (:videoIds)",
    )
    suspend fun getProgressFor(videoIds: List<String>): List<WatchProgress>

    /**
     * Returns the most recently watched non-music, non-Short video **only if that specific video
     * is still in progress**.  By restricting to the maximum timestamp we avoid the
     * "stack fallback" problem where finishing one video causes the previous unfinished
     * video to pop up in the continue-watching mini-player instead.
     *
     * Criteria:
     *  - Must be the absolute latest watched video (by timestamp)
     *  - position saved (> 0)
     *  - less than 95% watched
     *  - more than 30 seconds of content remaining
     */
    @Query(
        """
        SELECT * FROM watch_history
        WHERE isMusic = 0
        AND isShort = 0
        AND isLocal = 0
        AND duration > 0
        AND position > 0
        AND (CAST(position AS REAL) / CAST(duration AS REAL)) < 0.95
        AND (duration - position) > 30000
        AND timestamp = (SELECT MAX(timestamp) FROM watch_history WHERE isMusic = 0 AND isShort = 0 AND isLocal = 0)
        LIMIT 1
    """,
    )
    suspend fun getLatestUnfinishedVideo(): WatchHistoryEntity?

    companion object {
        /** Matches either value in the page queries' 0/1 filters. */
        const val ANY = -1
    }
}

/** One row of [WatchHistoryDao.getProgressPage]. */
data class WatchProgress(
    val videoId: String,
    val position: Long,
    val duration: Long,
    val timestamp: Long,
    val isMusic: Boolean = false,
    val isLocal: Boolean = false,
    val isShort: Boolean = false,
)

/** Sums over every row, so a reader holding the rows can tell whether the table changed under it. */
data class WatchProgressFingerprint(
    val rowCount: Long,
    val positionSum: Long,
    val durationSum: Long,
    val timestampSum: Long,
    val flagSum: Long,
)

/** One row of [WatchHistoryDao.getChannelVideoCounts]. */
data class ChannelVideoCount(
    val channelId: String,
    val channelName: String,
    val videos: Int,
)

/** How many videos of one channel are in watch history. */
data class ChannelWatchCount(
    val channelId: String,
    val watched: Int,
)
