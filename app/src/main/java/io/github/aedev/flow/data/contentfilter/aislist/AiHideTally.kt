package io.github.aedev.flow.data.contentfilter.aislist

import android.content.Context
import android.util.Log
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** Where [AiListMatcher] reports what a surface left out; labels and banners never report. */
interface AiHideSink {
    fun recordChannel(
        id: String,
        name: String,
    )

    fun recordArtist(
        id: String,
        name: String,
    )

    companion object {
        val NONE =
            object : AiHideSink {
                override fun recordChannel(
                    id: String,
                    name: String,
                ) = Unit

                override fun recordArtist(
                    id: String,
                    name: String,
                ) = Unit
            }
    }
}

/** A channel or artist the filter hid, with the time it was first hidden. */
@Serializable
data class AiHiddenEntry(
    val id: String,
    val name: String,
    val firstHiddenAtMs: Long,
)

/** How many channels and artists were hidden since [sinceMs]; [sinceMs] is null before the first hide. */
data class AiHideCounts(
    val channels: Int,
    val artists: Int,
    val sinceMs: Long?,
) {
    val isEmpty: Boolean get() = channels == 0 && artists == 0

    companion object {
        val EMPTY = AiHideCounts(0, 0, null)
    }
}

/** What was hidden, newest first. */
data class AiHiddenEntries(
    val channels: List<AiHiddenEntry>,
    val artists: List<AiHiddenEntry>,
) {
    /** Without the entries the viewer has shown again; their hides still count. */
    fun without(ids: Set<String>): AiHiddenEntries =
        if (ids.isEmpty()) this else AiHiddenEntries(channels.filterNot { it.id in ids }, artists.filterNot { it.id in ids })

    companion object {
        val EMPTY = AiHiddenEntries(emptyList(), emptyList())
    }
}

@Serializable
internal data class StoredAiHideTally(
    val sinceMs: Long = 0,
    val channels: List<AiHiddenEntry> = emptyList(),
    val artists: List<AiHiddenEntry> = emptyList(),
)

/**
 * The distinct channels and artists the AI filter hid for this profile (#2181). Feeds re-check the
 * same items constantly, so a known id costs one map lookup and only a new one schedules a save.
 * Kept in the profile's private folder: never backed up or synced.
 */
@Singleton
class AiHideTally internal constructor(
    private val file: () -> File,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val clock: () -> Long,
) : AiHideSink {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        @ApplicationScope scope: CoroutineScope,
    ) : this(
        file = { File(ProfileFiles.noBackupRoot(context), FILE_NAME) },
        scope = scope,
        io = Dispatchers.IO,
        clock = System::currentTimeMillis,
    )

    private val channels = ConcurrentHashMap<String, AiHiddenEntry>()
    private val artists = ConcurrentHashMap<String, AiHiddenEntry>()
    private val since = AtomicLong(0)
    private val version = MutableStateFlow(0L)
    private val fileLock = Mutex()
    private val loadStarted = AtomicBoolean(false)
    private val saveScheduled = AtomicBoolean(false)
    private var loaded = false

    val counts: Flow<AiHideCounts> =
        version
            .onStart { startLoad() }
            .map { AiHideCounts(channels.size, artists.size, since.get().takeIf { it > 0 }) }
            .distinctUntilChanged()

    val entries: Flow<AiHiddenEntries> =
        version
            .onStart { startLoad() }
            .map { AiHiddenEntries(channels.values.newestFirst(), artists.values.newestFirst()) }
            .flowOn(Dispatchers.Default)

    override fun recordChannel(
        id: String,
        name: String,
    ) = record(channels, id, name)

    override fun recordArtist(
        id: String,
        name: String,
    ) = record(artists, id, name)

    /** Starts counting again from the next hide. */
    suspend fun reset() =
        withContext(io) {
            fileLock.withLock {
                loaded = true
                channels.clear()
                artists.clear()
                since.set(0)
                write(StoredAiHideTally())
            }
            version.update { it + 1 }
        }

    private fun record(
        map: ConcurrentHashMap<String, AiHiddenEntry>,
        id: String,
        name: String,
    ) {
        if (id.isBlank()) return
        val known = map[id]
        if (known != null && (known.name.isNotBlank() || name.isBlank())) return
        startLoad()
        val now = clock()
        if (known == null) {
            if (map.putIfAbsent(id, AiHiddenEntry(id, name, now)) != null) return
            since.compareAndSet(0, now)
        } else if (!map.replace(id, known, known.copy(name = name))) {
            return
        }
        version.update { it + 1 }
        scheduleSave()
    }

    private fun startLoad() {
        if (!loadStarted.compareAndSet(false, true)) return
        scope.launch(io) {
            fileLock.withLock { loadLocked() }
            version.update { it + 1 }
        }
    }

    /** Merges the saved tally under what was recorded before it was read; the saved entries are older. */
    private fun loadLocked() {
        if (loaded) return
        loaded = true
        val saved =
            runCatching {
                AtomicFile(file()).takeIf { it.baseFile.exists() }?.readFully()?.decodeToString()?.let {
                    aiListJson.decodeFromString(StoredAiHideTally.serializer(), it)
                }
            }.onFailure { Log.w(TAG, "Unreadable AI hide tally", it) }.getOrNull() ?: return
        saved.channels.forEach { channels.merge(it.id, it, ::older) }
        saved.artists.forEach { artists.merge(it.id, it, ::older) }
        if (saved.sinceMs > 0) since.updateAndGet { current -> if (current == 0L) saved.sinceMs else minOf(current, saved.sinceMs) }
    }

    private fun scheduleSave() {
        if (!saveScheduled.compareAndSet(false, true)) return
        scope.launch(io) {
            delay(SAVE_DELAY_MS)
            saveScheduled.set(false)
            fileLock.withLock {
                loadLocked()
                write(StoredAiHideTally(since.get(), channels.values.toList(), artists.values.toList()))
            }
        }
    }

    private fun write(tally: StoredAiHideTally) {
        runCatching {
            val target = AtomicFile(file())
            target.baseFile.parentFile?.mkdirs()
            val stream = target.startWrite()
            try {
                stream.write(aiListJson.encodeToString(StoredAiHideTally.serializer(), tally).encodeToByteArray())
                target.finishWrite(stream)
            } catch (error: Throwable) {
                target.failWrite(stream)
                throw error
            }
        }.onFailure { Log.w(TAG, "Could not save the AI hide tally", it) }
    }

    private companion object {
        const val TAG = "AiHideTally"
        const val FILE_NAME = "ai_hidden_tally.json"
        const val SAVE_DELAY_MS = 5_000L

        fun Collection<AiHiddenEntry>.newestFirst(): List<AiHiddenEntry> = sortedByDescending { it.firstHiddenAtMs }

        fun older(
            current: AiHiddenEntry,
            saved: AiHiddenEntry,
        ): AiHiddenEntry =
            if (saved.firstHiddenAtMs <= current.firstHiddenAtMs) saved.copy(name = saved.name.ifBlank { current.name }) else current
    }
}
