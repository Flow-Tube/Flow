package io.github.aedev.flow.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * The music queue is saved on a timer so a killed app resumes near where it stopped. The timer used to
 * encode and rewrite the whole queue every 30 seconds whether or not anything had moved. These pin what
 * each save writes, and that what comes back after a restart is what it always was.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QueuePersistenceSaveTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class MemoryStore : DataStore<Preferences> {
        private val held = MutableStateFlow(emptyPreferences())
        var writes = 0
        var failures = 0

        val now: Preferences get() = held.value

        override val data: Flow<Preferences> = held

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (failures > 0) {
                failures--
                throw IOException("disk")
            }
            val updated = transform(held.value)
            writes++
            held.value = updated
            return updated
        }

        fun reset() {
            held.value = emptyPreferences()
        }
    }

    private val store = MemoryStore()
    private val queueJson = stringPreferencesKey("queue_json")
    private val savedAt = longPreferencesKey("saved_at")

    private fun track(id: String) = MusicTrack(videoId = id, title = id, artist = "Artist", thumbnailUrl = "t", duration = 200)

    private val tracks = listOf(track("a"), track("b"), track("c"))

    private fun state(
        queue: List<MusicTrack> = tracks,
        index: Int = 0,
        position: Long = 0L,
        trackId: String? = queue.getOrNull(index)?.videoId,
        shuffle: Boolean = false,
        repeat: Int = 0,
        automix: List<MusicTrack> = listOf(track("m")),
    ) = QueuePersistence.QueueState(queue, index, position, trackId, shuffle, repeat, savedAt = 0L, automix = automix)

    private fun TestScope.persistence(): QueuePersistence {
        val storeFile = File(folder.root, "music_queue.preferences_pb").apply { writeBytes(byteArrayOf(1)) }
        return QueuePersistence(
            storeOf = { store },
            resumableOf = { ResumableQueueFile(storeFile) },
            scope = backgroundScope,
            clock = { currentTime },
            io = StandardTestDispatcher(testScheduler),
        )
    }

    private suspend fun QueuePersistence.save(state: QueuePersistence.QueueState) =
        saveQueueImmediate(
            queue = state.queue,
            currentIndex = state.currentIndex,
            currentPosition = state.currentPosition,
            currentTrackId = state.currentTrackId,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
            automix = state.automix,
        )

    private fun assertRestores(
        restored: QueuePersistence.QueueState?,
        expected: QueuePersistence.QueueState,
    ) {
        assertThat(restored).isNotNull()
        assertThat(restored!!.copy(savedAt = 0L)).isEqualTo(expected)
    }

    @Test
    fun `a full save comes back as it was written`() =
        runTest {
            val persistence = persistence()
            val saved = state(index = 2, position = 61_500L, shuffle = true, repeat = 2)

            persistence.save(saved)

            assertRestores(persistence.restoreQueue(), saved)
        }

    @Test
    fun `an empty queue is never written`() =
        runTest {
            val persistence = persistence()

            persistence.save(state(queue = emptyList(), trackId = null))
            persistence.saveIfChanged(state(queue = emptyList(), trackId = null))

            assertThat(store.writes).isEqualTo(0)
            assertThat(persistence.restoreQueue()).isNull()
        }

    @Test
    fun `the first periodic save writes everything`() =
        runTest {
            val persistence = persistence()
            val current = state(index = 1, position = 12_000L)

            persistence.saveIfChanged(current)

            assertThat(store.writes).isEqualTo(1)
            assertRestores(persistence.restoreQueue(), current)
        }

    @Test
    fun `a periodic save of what is already on disk writes nothing`() =
        runTest {
            val persistence = persistence()
            val current = state(position = 12_000L)
            persistence.save(current)
            val before = store.now

            repeat(5) { persistence.saveIfChanged(state(position = 12_000L)) }

            assertThat(store.writes).isEqualTo(1)
            assertThat(store.now).isSameInstanceAs(before)
        }

    @Test
    fun `a moved position is saved without encoding the tracks again`() =
        runTest {
            val persistence = persistence()
            persistence.save(state(position = 12_000L))
            val encoded = store.now[queueJson]
            advanceTimeBy(30_000L)

            val moved = state(index = 1, position = 42_000L, shuffle = true, repeat = 1)
            persistence.saveIfChanged(moved)

            assertThat(store.writes).isEqualTo(2)
            assertThat(store.now[queueJson]).isSameInstanceAs(encoded)
            assertThat(store.now[savedAt]).isEqualTo(30_000L)
            assertRestores(persistence.restoreQueue(), moved)
        }

    @Test
    fun `a changed queue is saved in full`() =
        runTest {
            val persistence = persistence()
            persistence.save(state())
            val encoded = store.now[queueJson]

            val edited = state(queue = tracks + track("d"), index = 3, position = 5_000L)
            persistence.saveIfChanged(edited)

            assertThat(store.now[queueJson]).isNotEqualTo(encoded)
            assertRestores(persistence.restoreQueue(), edited)
        }

    @Test
    fun `changed automix is saved in full`() =
        runTest {
            val persistence = persistence()
            persistence.save(state())

            val refilled = state(automix = listOf(track("x"), track("y")))
            persistence.saveIfChanged(refilled)

            assertRestores(persistence.restoreQueue(), refilled)
        }

    @Test
    fun `a store that lost its tracks gets them back with the next periodic save`() =
        runTest {
            val persistence = persistence()
            persistence.save(state())
            store.reset()

            val moved = state(position = 9_000L)
            persistence.saveIfChanged(moved)

            assertRestores(persistence.restoreQueue(), moved)
        }

    @Test
    fun `a failed write is followed by a full one, not by a skip`() =
        runTest {
            val persistence = persistence()
            persistence.save(state())
            store.reset()
            store.failures = 1

            persistence.saveIfChanged(state(position = 9_000L))
            assertThat(persistence.restoreQueue()).isNull()

            persistence.saveIfChanged(state(position = 9_000L))

            assertRestores(persistence.restoreQueue(), state(position = 9_000L))
        }

    @Test
    fun `a failed full save does not make the next periodic save skip`() =
        runTest {
            val persistence = persistence()
            store.failures = 1
            persistence.save(state())
            assertThat(store.writes).isEqualTo(0)

            persistence.saveIfChanged(state())

            assertThat(store.writes).isEqualTo(1)
            assertRestores(persistence.restoreQueue(), state())
        }

    @Test
    fun `an explicit save always writes, even when nothing moved`() =
        runTest {
            val persistence = persistence()
            persistence.save(state())

            persistence.save(state())

            assertThat(store.writes).isEqualTo(2)
        }

    @Test
    fun `a paused player costs one write and then none`() =
        runTest {
            val persistence = persistence()
            persistence.startAutoSave { state(position = 12_000L) }

            advanceTimeBy(30_001L)
            assertThat(store.writes).isEqualTo(1)

            advanceTimeBy(3_600_000L)

            assertThat(store.writes).isEqualTo(1)
        }

    @Test
    fun `a playing player is saved each interval, and the result resumes where it was`() =
        runTest {
            val persistence = persistence()
            var position = 0L
            persistence.startAutoSave { state(position = position) }

            repeat(4) {
                position += 30_000L
                advanceTimeBy(30_000L)
                runCurrent()
            }

            assertThat(store.writes).isEqualTo(4)
            assertRestores(persistence.restoreQueue(), state(position = 120_000L))
        }

    @Test
    fun `nothing to save means no write, and saving starts once there is`() =
        runTest {
            val persistence = persistence()
            var current: QueuePersistence.QueueState? = null
            persistence.startAutoSave { current }

            advanceTimeBy(120_000L)
            assertThat(store.writes).isEqualTo(0)

            current = state(position = 3_000L)
            advanceTimeBy(30_000L)
            runCurrent()

            assertThat(store.writes).isEqualTo(1)
        }

    @Test
    fun `stopping the periodic save ends it`() =
        runTest {
            val persistence = persistence()
            var position = 0L
            persistence.startAutoSave { state(position = ++position) }
            advanceTimeBy(30_001L)
            assertThat(store.writes).isEqualTo(1)

            persistence.stopAutoSave()
            advanceTimeBy(600_000L)

            assertThat(store.writes).isEqualTo(1)
        }

    @Test
    fun `an edit saved after its delay is not written again by the periodic save`() =
        runTest {
            val persistence = persistence()
            val edited = state(queue = tracks + track("d"))
            persistence.startAutoSave { edited }

            persistence.saveQueueDebounced(
                queue = edited.queue,
                currentIndex = edited.currentIndex,
                currentPosition = edited.currentPosition,
                currentTrackId = edited.currentTrackId,
                shuffleEnabled = edited.shuffleEnabled,
                repeatMode = edited.repeatMode,
                automix = edited.automix,
            )
            advanceTimeBy(5_001L)
            assertThat(store.writes).isEqualTo(1)

            advanceTimeBy(120_000L)

            assertThat(store.writes).isEqualTo(1)
            assertRestores(persistence.restoreQueue(), edited)
        }

    @Test
    fun `a superseded delayed save is dropped`() =
        runTest {
            val persistence = persistence()
            val first = state(position = 1_000L)
            persistence.saveQueueDebounced(first.queue, first.currentIndex, first.currentPosition, first.currentTrackId)
            persistence.cancelPendingSave()
            advanceUntilIdle()

            assertThat(store.writes).isEqualTo(0)
        }
}
