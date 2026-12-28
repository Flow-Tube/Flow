package io.github.aedev.flow.data.shorts.log

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.data.shorts.ShortWatchClassifier
import io.github.aedev.flow.data.shorts.feed.ShortsReelOrigin
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which reels were on screen, where each came from and how it was left, kept outside backups and only
 * while recording is on in Diagnostics. It leaves the device only when the viewer exports it.
 */
@Singleton
class ShortsReelLog
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: PlayerPreferences,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + PerformanceDispatcher.diskIO)
        private val lock = Mutex()
        private val file by lazy { ShortsReelLogFile(File(ProfileFiles.noBackupRoot(context), "neuro/shorts_log.jsonl")) }

        private val origins =
            object : LinkedHashMap<String, ShortsReelOrigin>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ShortsReelOrigin>?): Boolean = size > ORIGINS_KEPT
            }

        suspend fun isRecording(): Boolean = preferences.homeSnapshotRecording.first()

        /** Told of every page, recording or not, so that reels already loaded are known when it is switched on. */
        internal fun served(page: Map<String, ShortsReelOrigin>) = synchronized(origins) { origins.putAll(page) }

        /** [short] left the screen after [loops] whole plays and [positionMs] of another. */
        internal fun viewed(
            short: ShortVideo,
            view: ShortsReelView,
        ) = write(
            line(ShortsReelEvent.VIEW, short).copy(
                place = view.place,
                lengthMs = view.lengthMs,
                positionMs = view.positionMs,
                loops = view.loops,
                finished = view.finished,
                auto = view.auto,
                speed = view.speed,
            ),
        )

        internal fun acted(
            short: ShortVideo,
            event: ShortsReelEvent,
        ) = write(line(event, short))

        suspend fun isEmpty(): Boolean = withFile { it.isEmpty() } ?: true

        suspend fun export(output: OutputStream): Boolean = withFile { it.export(output) } ?: false

        suspend fun clear() {
            withFile { it.clear() }
        }

        private fun line(
            event: ShortsReelEvent,
            short: ShortVideo,
        ): ShortsReelLine {
            val origin = synchronized(origins) { origins[short.id] }
            return ShortsReelLine(
                at = System.currentTimeMillis(),
                event = event,
                id = short.id,
                title = short.title.ifBlank { null },
                channelId = short.channelId.ifBlank { null },
                channel = short.channelName.ifBlank { null },
                lane = origin?.lane?.name,
                page = origin?.page,
                slot = origin?.slot,
                seed = origin?.seedId,
                seedKind = origin?.seedKind?.name,
                seedPercent = origin?.seedPercent,
                query = origin?.query,
                even = origin?.evenLanes,
            )
        }

        private fun write(line: ShortsReelLine) {
            scope.launch { if (isRecording()) withFile { it.append(line) } }
        }

        private suspend fun <T> withFile(action: (ShortsReelLogFile) -> T): T? =
            withContext(PerformanceDispatcher.diskIO) {
                lock.withLock {
                    runCatching { action(file) }.onFailure { Log.e(TAG, "The Shorts log could not be read or written", it) }.getOrNull()
                }
            }

        private companion object {
            const val TAG = "ShortsReelLog"
            const val ORIGINS_KEPT = 1_000
        }
    }

/** How one reel was left. */
internal data class ShortsReelView(
    val place: Int,
    val lengthMs: Long,
    val positionMs: Long,
    val loops: Int,
    val finished: Boolean,
    val auto: Boolean,
    val speed: Float,
) {
    /** Swiped away early, by the rule the engine learns from. */
    val skipped: Boolean
        get() =
            !finished && loops == 0 &&
                ShortWatchClassifier.classifyAbandon(positionMs, lengthMs, 0)?.interaction == InteractionType.SKIPPED
}
