package io.github.aedev.flow.sync2.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction

/** When this device last wrote a snapshot of each link, and how many batch bytes it merged since. */
@Entity(tableName = "snapshots")
data class SnapshotRow(
    @PrimaryKey val link: String,
    val writtenMs: Long,
    val mergedBytes: Long = 0,
)

@Dao
interface SnapshotDao {
    @Query("INSERT OR IGNORE INTO snapshots (link, writtenMs, mergedBytes) VALUES (:link, :nowMs, 0)")
    suspend fun startLink(
        link: String,
        nowMs: Long,
    )

    @Query("UPDATE snapshots SET mergedBytes = mergedBytes + :bytes WHERE link = :link")
    suspend fun addMerged(
        link: String,
        bytes: Long,
    )

    /**
     * Counts merged or uploaded batch bytes toward the next snapshot; the first call starts the link's age.
     * Two statements, not an UPSERT: Android 8 to 10 ship SQLite 3.18 and 3.22, and UPSERT needs 3.24 (#2674).
     */
    @Transaction
    suspend fun noteMerged(
        link: String,
        bytes: Long,
        nowMs: Long,
    ) {
        startLink(link, nowMs)
        addMerged(link, bytes)
    }

    @Query("SELECT * FROM snapshots WHERE link = :link")
    suspend fun forLink(link: String): SnapshotRow?

    /** After this device removed another, its next sync writes a snapshot under the new epoch. */
    @Query("UPDATE snapshots SET writtenMs = 0")
    suspend fun snapshotSoon()

    @Query("UPDATE snapshots SET writtenMs = :nowMs, mergedBytes = 0 WHERE link = :link")
    suspend fun written(
        link: String,
        nowMs: Long,
    )
}
