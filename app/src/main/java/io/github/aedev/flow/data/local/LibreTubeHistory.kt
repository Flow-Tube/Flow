package io.github.aedev.flow.data.local

import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import java.io.InputStream

private const val MS_PER_SECOND = 1_000L

@Serializable
private data class LibreTubeBackup(
    val watchHistory: List<LibreTubeWatched>? = null,
    val watchPositions: List<LibreTubePosition>? = null,
)

@Serializable
private data class LibreTubeWatched(
    val videoId: String = "",
    val title: String? = null,
    val uploader: String? = null,
    val uploaderUrl: String? = null,
    val thumbnailUrl: String? = null,
    val duration: Long? = null,
    val isShort: Boolean = false,
)

@Serializable
private data class LibreTubePosition(
    val videoId: String = "",
    val position: Long = 0L,
)

/**
 * The watch history in a LibreTube backup. LibreTube lists videos oldest first and stores no date for
 * them, so they are dated a second apart, ending at the time given for the newest.
 */
internal object LibreTubeHistory {
    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

    /** The videos in [source], newest first, with the newest dated [newestTimestamp]. */
    @OptIn(ExperimentalSerializationApi::class)
    fun read(
        source: InputStream,
        newestTimestamp: Long,
    ): List<VideoHistoryEntry> {
        val backup = json.decodeFromStream<LibreTubeBackup>(source)
        val positions = backup.watchPositions.orEmpty().associate { it.videoId to it.position }
        return backup.watchHistory
            .orEmpty()
            .filter { it.videoId.isNotBlank() && !it.title.isNullOrBlank() }
            .asReversed()
            .mapIndexed { index, watched ->
                watched.toEntry(
                    position = positions[watched.videoId] ?: 0L,
                    timestamp = newestTimestamp - index * MS_PER_SECOND,
                )
            }
    }

    private fun LibreTubeWatched.toEntry(
        position: Long,
        timestamp: Long,
    ): VideoHistoryEntry {
        val durationMs = (duration ?: 0L).coerceAtLeast(0L) * MS_PER_SECOND
        val reached = position.coerceAtLeast(0L)
        return VideoHistoryEntry(
            videoId = videoId,
            position = if (durationMs > 0L) reached.coerceAtMost(durationMs) else reached,
            duration = durationMs,
            timestamp = timestamp,
            title = title.orEmpty(),
            thumbnailUrl = thumbnailUrl.orEmpty().ifBlank { ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoId) },
            channelName = uploader.orEmpty(),
            channelId = extractImportedChannelId(uploaderUrl),
            isShort = isShort,
        )
    }
}
