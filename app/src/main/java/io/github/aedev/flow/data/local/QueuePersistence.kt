package io.github.aedev.flow.data.local

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.withTypedArtists
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.data.profile.StoreScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val QUEUE_STORE_NAME = "music_queue"

private val Context.queueDataStore: DataStore<Preferences> by safePreferencesDataStore(
    name = QUEUE_STORE_NAME,
    scope = StoreScope.PROFILE_PRIVATE,
)

class QueuePersistence internal constructor(
    storeOf: () -> DataStore<Preferences>,
    resumableOf: () -> ResumableQueueFile,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    private val clock: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private constructor(context: Context) : this(
        storeOf = { context.queueDataStore },
        resumableOf = { ResumableQueueFile(ProfileFiles.preferences(context, StoreScope.PROFILE_PRIVATE, QUEUE_STORE_NAME)) },
    )

    companion object {
        private const val TAG = "QueuePersistence"
        private const val SAVE_DEBOUNCE_MS = 5_000L // Debounce saves to every 5 seconds
        private const val AUTO_SAVE_INTERVAL_MS = 30_000L // Auto-save every 30 seconds

        private val QUEUE_KEY = stringPreferencesKey("queue_json")
        private val CURRENT_INDEX_KEY = intPreferencesKey("current_index")
        private val CURRENT_POSITION_KEY = longPreferencesKey("current_position")
        private val CURRENT_TRACK_ID_KEY = stringPreferencesKey("current_track_id")
        private val SHUFFLE_ENABLED_KEY = stringPreferencesKey("shuffle_enabled")
        private val REPEAT_MODE_KEY = intPreferencesKey("repeat_mode")
        private val SAVED_AT_KEY = longPreferencesKey("saved_at")
        private val AUTOMIX_KEY = stringPreferencesKey("automix_json")

        @Volatile
        private var instance: QueuePersistence? = null

        fun getInstance(context: Context): QueuePersistence =
            instance ?: synchronized(this) {
                instance ?: QueuePersistence(context.applicationContext).also { instance = it }
            }
    }

    private val gson = Gson()
    private val saveMutex = Mutex()
    private val store by lazy(storeOf)

    private var saveJob: Job? = null
    private var autoSaveJob: Job? = null
    private var lastSaveTime = 0L
    private val resumable by lazy(resumableOf)

    /** What the last write put on disk; null before the first one and after one that failed. Guarded by [saveMutex]. */
    private var onDisk: QueueSaveMark? = null

    /**
     * Data class holding all queue state for persistence
     */
    data class QueueState(
        val queue: List<MusicTrack>,
        val currentIndex: Int,
        val currentPosition: Long,
        val currentTrackId: String?,
        val shuffleEnabled: Boolean,
        val repeatMode: Int, // 0=OFF, 1=ALL, 2=ONE
        val savedAt: Long,
        val automix: List<MusicTrack> = emptyList(),
    )

    /**
     * Save queue state with debouncing to prevent excessive disk writes
     */
    fun saveQueueDebounced(
        queue: List<MusicTrack>,
        currentIndex: Int,
        currentPosition: Long,
        currentTrackId: String?,
        shuffleEnabled: Boolean = false,
        repeatMode: Int = 0,
        automix: List<MusicTrack> = emptyList(),
    ) {
        saveJob?.cancel()
        saveJob =
            scope.launch {
                delay(SAVE_DEBOUNCE_MS)
                saveQueueImmediate(queue, currentIndex, currentPosition, currentTrackId, shuffleEnabled, repeatMode, automix)
            }
    }

    /** Drops a debounced save that an immediate save is about to supersede; it would write older state. */
    fun cancelPendingSave() {
        saveJob?.cancel()
    }

    /**
     * Immediately save queue state (use for critical moments like app pause)
     */
    suspend fun saveQueueImmediate(
        queue: List<MusicTrack>,
        currentIndex: Int,
        currentPosition: Long,
        currentTrackId: String?,
        shuffleEnabled: Boolean = false,
        repeatMode: Int = 0,
        automix: List<MusicTrack> = emptyList(),
    ) {
        if (queue.isEmpty()) return
        val state = QueueState(queue, currentIndex, currentPosition, currentTrackId, shuffleEnabled, repeatMode, clock(), automix)
        saveMutex.withLock { writeAll(state, markOf(state)) }
    }

    /**
     * The periodic save. Nothing is written when the disk already holds [state], and only where playback
     * stands when the tracks are the ones already there: a long queue is not encoded again every interval.
     */
    internal suspend fun saveIfChanged(state: QueueState) {
        if (state.queue.isEmpty()) return
        saveMutex.withLock {
            val mark = markOf(state)
            when (planQueueSave(onDisk, mark)) {
                QueueSavePlan.SKIP -> Unit
                QueueSavePlan.PLAYBACK_ONLY -> if (!writePlayback(state, mark)) writeAll(state, mark)
                QueueSavePlan.FULL -> writeAll(state, mark)
            }
        }
    }

    private fun markOf(state: QueueState) =
        QueueSaveMark.of(
            queue = state.queue,
            automix = state.automix,
            currentIndex = state.currentIndex,
            currentPosition = state.currentPosition,
            currentTrackId = state.currentTrackId,
            shuffleEnabled = state.shuffleEnabled,
            repeatMode = state.repeatMode,
        )

    private suspend fun writeAll(
        state: QueueState,
        mark: QueueSaveMark,
    ) {
        try {
            val now = clock()
            store.edit { prefs ->
                prefs[QUEUE_KEY] = gson.toJson(state.queue)
                prefs.setPlayback(state, now)
                prefs[AUTOMIX_KEY] = gson.toJson(state.automix)
            }
            saved(mark, now)
            Log.d(
                TAG,
                "Queue saved: ${state.queue.size} tracks, index=${state.currentIndex}, pos=${state.currentPosition}, " +
                    "automix=${state.automix.size}",
            )
        } catch (e: Exception) {
            onDisk = null
            Log.e(TAG, "Failed to save queue", e)
        }
    }

    /** False when the store holds no tracks to go with it, as after a reset; the caller then writes everything. */
    private suspend fun writePlayback(
        state: QueueState,
        mark: QueueSaveMark,
    ): Boolean =
        try {
            val now = clock()
            var written = false
            store.edit { prefs ->
                written = prefs.contains(QUEUE_KEY) && prefs.contains(AUTOMIX_KEY)
                if (written) prefs.setPlayback(state, now)
            }
            if (written) saved(mark, now)
            written
        } catch (e: Exception) {
            onDisk = null
            Log.e(TAG, "Failed to save queue position", e)
            true
        }

    private fun MutablePreferences.setPlayback(
        state: QueueState,
        now: Long,
    ) {
        this[CURRENT_INDEX_KEY] = state.currentIndex
        this[CURRENT_POSITION_KEY] = state.currentPosition
        this[CURRENT_TRACK_ID_KEY] = state.currentTrackId ?: ""
        this[SHUFFLE_ENABLED_KEY] = state.shuffleEnabled.toString()
        this[REPEAT_MODE_KEY] = state.repeatMode
        this[SAVED_AT_KEY] = now
    }

    private suspend fun saved(
        mark: QueueSaveMark,
        now: Long,
    ) {
        onDisk = mark
        lastSaveTime = now
        withContext(io) { resumable.markReadable() }
    }

    /**
     * Restore queue state from persistent storage
     */
    suspend fun restoreQueue(): QueueState? {
        val restored = readQueue()
        withContext(io) { if (restored == null) resumable.markUnreadable() else resumable.markReadable() }
        return restored
    }

    private suspend fun readQueue(): QueueState? {
        return try {
            val prefs = store.data.first()

            val queueJson = prefs[QUEUE_KEY] ?: return null
            val type = object : TypeToken<List<MusicTrack>>() {}.type
            val queue: List<MusicTrack> =
                gson.fromJson<List<MusicTrack>>(queueJson, type)?.map { it.withTypedArtists() } ?: return null

            if (queue.isEmpty()) return null

            val automixJson = prefs[AUTOMIX_KEY]
            val automix: List<MusicTrack> =
                if (!automixJson.isNullOrBlank()) {
                    gson.fromJson<List<MusicTrack>>(automixJson, type)?.map { it.withTypedArtists() } ?: emptyList()
                } else {
                    emptyList()
                }

            val state =
                QueueState(
                    queue = queue,
                    currentIndex = prefs[CURRENT_INDEX_KEY] ?: 0,
                    currentPosition = prefs[CURRENT_POSITION_KEY] ?: 0L,
                    currentTrackId = prefs[CURRENT_TRACK_ID_KEY]?.takeIf { it.isNotBlank() },
                    shuffleEnabled = prefs[SHUFFLE_ENABLED_KEY]?.toBooleanStrictOrNull() ?: false,
                    repeatMode = prefs[REPEAT_MODE_KEY] ?: 0,
                    savedAt = prefs[SAVED_AT_KEY] ?: 0L,
                    automix = automix,
                )

            Log.d(TAG, "Queue restored: ${queue.size} tracks, saved ${(System.currentTimeMillis() - state.savedAt) / 1000}s ago")
            state
        } catch (e: Exception) {
            Log.e(TAG, "Failed to restore queue", e)
            null
        }
    }

    /**
     * Start automatic periodic saving
     */
    fun startAutoSave(getQueueState: () -> QueueState?) {
        autoSaveJob?.cancel()
        autoSaveJob =
            scope.launch {
                while (true) {
                    delay(AUTO_SAVE_INTERVAL_MS)
                    getQueueState()?.let { saveIfChanged(it) }
                }
            }
    }

    /**
     * Stop automatic saving (call when service/player is stopped)
     */
    fun stopAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = null
    }

    /** Whether a Play button may resume the saved queue; see [ResumableQueueFile]. */
    fun hasResumableQueue(): Boolean = resumable.canResume()
}
