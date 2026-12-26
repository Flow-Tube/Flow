package io.github.aedev.flow.data.video

import android.content.Context
import android.util.Log
import androidx.core.util.AtomicFile
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.profile.ProfileFiles
import io.github.aedev.flow.player.queue.QueueSourceSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** How close to its end a stored part of a longer queue may be played before the part is taken again. */
private const val REFRESH_BEFORE_END = 100

/** Playlists kept for videos reopened from History. */
internal const val RECENT_QUEUE_LIMIT = 20

/**
 * The playlists videos were last played from, so one reopened from History carries on with the rest
 * of its list. Each list is its own file, written only when its videos change; moving through it
 * rewrites just the small index of which videos were played from where.
 */
@Singleton
class RecentVideoQueues internal constructor(
    private val folder: () -> File,
    private val savingBlocked: suspend () -> Boolean,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        preferences: PlayerPreferences,
    ) : this(
        folder = { File(ProfileFiles.noBackupRoot(context), FOLDER_NAME) },
        savingBlocked = preferences::isWatchHistorySavingBlocked,
    )

    private val lock = Mutex()

    /**
     * Notes that [playing] is what plays now: from the list [title] when [queue] holds it, else on
     * its own, which ends any earlier link to a list. Nothing is kept while History is off.
     */
    suspend fun onPlaying(
        playing: Video,
        queue: List<Video>,
        index: Int,
        title: String?,
        source: QueueSourceSpec?,
    ) {
        // Between two videos the queue and the player can disagree for a moment; that says nothing about either.
        if (queue.isNotEmpty() && queue.getOrNull(index)?.id != playing.id) return
        if (savingBlocked()) return
        safely {
            val entries = readIndex()
            val listed = !title.isNullOrBlank() && queue.size > 1 && !LocalMediaIds.isLocal(playing.id)
            val updated = if (listed) entries.playedFrom(title, playing.id, queue, index, source) else entries.withoutLinkTo(playing.id)
            if (updated != entries) writeIndex(updated)
        }
    }

    /** The list [videoId] was last played from, set to start at it, or null when it was last played alone. */
    suspend fun find(videoId: String): SavedVideoQueue? =
        safely {
            val entry = readIndex().firstOrNull { videoId in it.played } ?: return@safely null
            val queue = readQueue(entry.key)?.toSavedQueue() ?: return@safely null
            val index = queue.videos.indexOfFirst { it.id == videoId }
            queue.copy(index = index).takeIf { index >= 0 }
        }

    suspend fun clear() {
        safely { folder().deleteRecursively() }
    }

    private fun List<RecentQueue>.playedFrom(
        title: String,
        videoId: String,
        queue: List<Video>,
        index: Int,
        source: QueueSourceSpec?,
    ): List<RecentQueue> {
        val ids = queue.map { it.id }
        // Two playlists can share a name; the same one played again shares videos too.
        val known = firstOrNull { it.title == title && readQueue(it.key)?.sharesVideoWith(ids) == true }
        val key = known?.key ?: UUID.randomUUID().toString()
        val stored = known?.let { readQueue(it.key) }
        val current = queue.toStoredQueue(index, title, source)
        val kept = if (stored?.covers(videoId, current, ids) == true) stored else current.also { writeQueue(key, it) }
        val keptIds = kept.items.mapTo(HashSet()) { it.id }
        val entry = RecentQueue(key, title, (known?.played.orEmpty() + videoId).filterTo(LinkedHashSet()) { it in keptIds })
        val all = listOf(entry) + withoutLinkTo(videoId).filterNot { it.key == key }
        all.drop(RECENT_QUEUE_LIMIT).forEach { queueFile(it.key).delete() }
        return all.take(RECENT_QUEUE_LIMIT)
    }

    private fun List<RecentQueue>.withoutLinkTo(videoId: String) =
        map { if (videoId in it.played) it.copy(played = it.played - videoId) else it }

    private suspend fun <T> safely(block: () -> T): T? =
        try {
            withContext(Dispatchers.IO) { lock.withLock { block() } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Recent playlists not available", e)
            null
        }

    private fun queueFile(key: String) = File(folder(), "$key.json")

    private fun readIndex(): List<RecentQueue> = read(File(folder(), INDEX_NAME)) { QueuesJson.decodeFromString(it) } ?: emptyList()

    private fun writeIndex(entries: List<RecentQueue>) = write(File(folder(), INDEX_NAME), QueuesJson.encodeToString(entries))

    private fun readQueue(key: String): StoredQueue? = read(queueFile(key)) { QueuesJson.decodeFromString<StoredQueue>(it) }

    private fun writeQueue(
        key: String,
        queue: StoredQueue,
    ) = write(queueFile(key), QueuesJson.encodeToString(queue))

    private fun <T> read(
        file: File,
        decode: (String) -> T,
    ): T? = if (file.exists()) runCatching { decode(file.readText()) }.getOrNull() else null

    private fun write(
        file: File,
        text: String,
    ) {
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(text.toByteArray())
            atomic.finishWrite(out)
        } catch (e: IOException) {
            atomic.failWrite(out)
            throw e
        }
    }

    private companion object {
        const val TAG = "RecentVideoQueues"
        const val FOLDER_NAME = "recent_video_queues"
        const val INDEX_NAME = "index.json"
        val QueuesJson = Json { ignoreUnknownKeys = true }
    }
}

/** A kept list, newest first in the index: its file's [key] and the videos last [played] from it. */
@Serializable
private data class RecentQueue(
    val key: String,
    val title: String,
    val played: Set<String>,
)

private fun StoredQueue.sharesVideoWith(ids: List<String>): Boolean {
    val mine = items.mapTo(HashSet()) { it.id }
    return ids.any { it in mine }
}

/**
 * Whether this stored part still stands for the playing queue: it is a run of the queue's own [ids]
 * that holds [videoId], with enough after it when the queue goes on past what was stored.
 */
private fun StoredQueue.covers(
    videoId: String,
    current: StoredQueue,
    ids: List<String>,
): Boolean {
    val mine = items.map { it.id }
    val position = mine.indexOf(videoId)
    val start = ids.indexOf(mine.first())
    val end = start + mine.size
    if (position < 0 || start < 0 || end > ids.size || ids.subList(start, end) != mine) return false
    if (end == ids.size) return source == current.source
    return mine.size == SAVED_QUEUE_LIMIT && position < mine.size - REFRESH_BEFORE_END
}
