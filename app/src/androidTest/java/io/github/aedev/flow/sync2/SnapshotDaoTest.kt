package io.github.aedev.flow.sync2

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aedev.flow.sync2.data.LinkedDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on the device's own SQLite, which a JVM test can't: Android 8 to 10 ship 3.18 and 3.22 (#2674). */
@RunWith(AndroidJUnit4::class)
class SnapshotDaoTest {
    private lateinit var db: LinkedDatabase

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), LinkedDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun the_first_note_starts_the_age_and_later_ones_only_add_bytes() =
        runBlocking {
            val snapshots = db.snapshots()
            snapshots.noteMerged("link", 100, nowMs = 1_000)
            snapshots.noteMerged("link", 50, nowMs = 9_000)

            val row = checkNotNull(snapshots.forLink("link"))
            assertEquals(1_000, row.writtenMs)
            assertEquals(150, row.mergedBytes)
        }

    @Test
    fun writing_a_snapshot_resets_the_bytes_and_the_age() =
        runBlocking {
            val snapshots = db.snapshots()
            snapshots.noteMerged("", 100, nowMs = 1_000)
            snapshots.written("", nowMs = 5_000)
            snapshots.noteMerged("", 7, nowMs = 6_000)

            val row = checkNotNull(snapshots.forLink(""))
            assertEquals(5_000, row.writtenMs)
            assertEquals(7, row.mergedBytes)
        }
}
