package io.github.aedev.flow.data.video

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.safePreferencesDataStore
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.profile.StoreScope
import io.github.aedev.flow.player.queue.QueueSourceSpec
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

private val Context.videoQueueStore by safePreferencesDataStore(name = "video_queue", scope = StoreScope.PROFILE_PRIVATE)
private val QueueKey = stringPreferencesKey("queue_json")
private val QueueJson = Json { ignoreUnknownKeys = true }

/**
 * A video queue as it was left: its videos, the one playing, the title it was started under, and
 * where its later videos load from when it was still loading its playlist. [savedAtMs] is 0 for a
 * queue saved before Flow kept the time.
 */
data class SavedVideoQueue(
    val videos: List<Video>,
    val index: Int,
    val title: String?,
    val source: QueueSourceSpec? = null,
    val savedAtMs: Long = 0L,
)

@Serializable
internal data class StoredQueue(
    val items: List<StoredQueueItem>,
    val index: Int,
    val title: String? = null,
    val source: QueueSourceSpec? = null,
    val savedAtMs: Long = 0L,
)

@Serializable
internal data class StoredQueueItem(
    val id: String,
    val title: String,
    val channelName: String,
    val channelId: String,
    val thumbnailUrl: String,
    val duration: Int,
    val isMusic: Boolean = false,
    val isShort: Boolean = false,
    val viewCount: Long = 0,
    val uploadDate: String = "",
    val timestamp: Long = 0,
    val timestampIsExact: Boolean = false,
)

/** Keeps the video queue across process death, the way the music player keeps its own. */
@Singleton
class VideoQueueStore
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
    ) {
        suspend fun save(
            videos: List<Video>,
            index: Int,
            title: String?,
            source: QueueSourceSpec? = null,
        ) {
            context.videoQueueStore.edit { prefs ->
                if ((videos.size < 2 && source == null) || index !in videos.indices) {
                    prefs.remove(QueueKey)
                } else {
                    val stored = videos.toStoredQueue(index, title, source).copy(savedAtMs = System.currentTimeMillis())
                    prefs[QueueKey] = QueueJson.encodeToString(StoredQueue.serializer(), stored)
                }
            }
        }

        suspend fun load(): SavedVideoQueue? {
            val raw = context.videoQueueStore.data.first()[QueueKey] ?: return null
            val stored = runCatching { QueueJson.decodeFromString(StoredQueue.serializer(), raw) }.getOrNull() ?: return null
            return stored.toSavedQueue().takeIf { it.index in it.videos.indices }
        }
    }

/** The part of this queue around [index] that is saved; see [SavedQueueWindow]. */
internal fun List<Video>.toStoredQueue(
    index: Int,
    title: String?,
    source: QueueSourceSpec?,
): StoredQueue {
    val window = SavedQueueWindow.around(size, index, hasSource = source != null)
    return StoredQueue(
        items = subList(window.start, window.end).map { it.toStored() },
        index = index - window.start,
        title = title,
        source = source.takeIf { window.keepsSource },
    )
}

internal fun StoredQueue.toSavedQueue() = SavedVideoQueue(items.map { it.toVideo() }, index, title, source, savedAtMs)

private fun Video.toStored() =
    StoredQueueItem(
        id = id,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = duration,
        isMusic = isMusic,
        isShort = isShort,
        viewCount = viewCount,
        uploadDate = uploadDate,
        timestamp = timestamp,
        timestampIsExact = timestampIsExact,
    )

private fun StoredQueueItem.toVideo() =
    Video(
        id = id,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = duration,
        viewCount = viewCount,
        uploadDate = uploadDate,
        timestamp = timestamp,
        timestampIsExact = timestampIsExact,
        isMusic = isMusic,
        isShort = isShort,
    )
