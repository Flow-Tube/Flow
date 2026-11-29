package io.github.aedev.flow.data.video

import io.github.aedev.flow.data.model.Video
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** The quality new uploads from chosen channels download at; [SAME_AS_DOWNLOADS] follows the default download quality. */
enum class ChannelAutoDownloadQuality(
    val audioOnly: Boolean,
    val targetHeight: Int?,
) {
    SAME_AS_DOWNLOADS(false, null),
    BEST(false, 0),
    Q_2160P(false, 2160),
    Q_1440P(false, 1440),
    Q_1080P(false, 1080),
    Q_720P(false, 720),
    Q_480P(false, 480),
    AUDIO_ONLY(true, null),
    ;

    companion object {
        fun fromStorage(value: String?): ChannelAutoDownloadQuality = entries.firstOrNull { it.name == value } ?: SAME_AS_DOWNLOADS
    }
}

/** A new upload held back until the device is on Wi-Fi, with what its download row shows. */
@Serializable
internal data class PendingChannelDownload(
    val videoId: String,
    val channelId: String,
    val isShort: Boolean,
    val title: String = "",
    val channelName: String = "",
    val thumbnailUrl: String = "",
    val duration: Int = 0,
    val queuedAt: Long = 0L,
) {
    fun toVideo(): Video =
        Video(
            id = videoId,
            title = title,
            channelName = channelName,
            channelId = channelId,
            thumbnailUrl = thumbnailUrl,
            duration = duration,
            viewCount = 0,
            uploadDate = "",
            timestamp = 0L,
            isShort = isShort,
        )

    companion object {
        fun of(
            video: Video,
            queuedAt: Long,
        ) = PendingChannelDownload(
            videoId = video.id,
            channelId = video.channelId,
            isShort = video.isShort,
            title = video.title,
            channelName = video.channelName,
            thumbnailUrl = video.thumbnailUrl,
            duration = video.duration,
            queuedAt = queuedAt,
        )
    }
}

/** The stored form of the pending set: one JSON object per entry, newest [MAX_PENDING] kept. */
internal object PendingChannelDownloads {
    const val MAX_PENDING = 200

    private val json = Json { ignoreUnknownKeys = true }

    fun encode(entry: PendingChannelDownload): String = json.encodeToString(PendingChannelDownload.serializer(), entry)

    fun decode(stored: Set<String>): List<PendingChannelDownload> =
        stored
            .mapNotNull { value ->
                try {
                    json.decodeFromString(PendingChannelDownload.serializer(), value)
                } catch (_: SerializationException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }.sortedBy { it.queuedAt }

    /** [stored] with [added] in it, one entry per video, dropping the oldest past [MAX_PENDING]. */
    fun add(
        stored: Set<String>,
        added: List<PendingChannelDownload>,
    ): Set<String> =
        (decode(stored) + added)
            .associateBy { it.videoId }
            .values
            .sortedBy { it.queuedAt }
            .takeLast(MAX_PENDING)
            .mapTo(LinkedHashSet(), ::encode)

    /** [stored] without the entries for [videoIds]. */
    fun remove(
        stored: Set<String>,
        videoIds: Set<String>,
    ): Set<String> = decode(stored).filterNot { it.videoId in videoIds }.mapTo(LinkedHashSet(), ::encode)

    /**
     * What the Wi-Fi drain queues: nothing while the feature is off, and only entries whose channel is
     * still chosen and whose video has no download row yet ([hasRow]).
     */
    fun toQueue(
        pending: List<PendingChannelDownload>,
        enabled: Boolean,
        channels: Set<String>,
        hasRow: (String) -> Boolean,
    ): List<PendingChannelDownload> = if (!enabled) emptyList() else pending.filter { it.channelId in channels && !hasRow(it.videoId) }
}
