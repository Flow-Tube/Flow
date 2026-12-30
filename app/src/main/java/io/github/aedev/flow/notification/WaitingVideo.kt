package io.github.aedev.flow.notification

import io.github.aedev.flow.data.local.ChannelSubscription
import kotlinx.serialization.Serializable

/**
 * A new video YouTube gave no answer for, whose alert waits for the next check because the viewer's
 * settings depend on what it is. The channel's pointer has moved past it, so the feed won't list it as new again.
 */
@Serializable
internal data class WaitingVideo(
    val videoId: String,
    val channelId: String,
    val title: String,
    val channelName: String,
    val thumbnailUrl: String? = null,
    val sinceMs: Long,
) {
    fun toEntry(belled: Boolean) =
        CheckedEntry(
            channelId = channelId,
            belled = belled,
            isShort = false,
            video =
                SubscriptionNotifications.NewVideoEntry(
                    channelName = channelName,
                    videoTitle = title,
                    videoId = videoId,
                    thumbnailUrl = thumbnailUrl,
                ),
            waitingSinceMs = sinceMs,
        )

    companion object {
        fun of(
            entry: CheckedEntry,
            now: Long,
        ) = WaitingVideo(
            videoId = entry.video.videoId,
            channelId = entry.channelId,
            title = entry.video.videoTitle,
            channelName = entry.video.channelName,
            thumbnailUrl = entry.video.thumbnailUrl,
            sinceMs = entry.waitingSinceMs ?: now,
        )
    }
}

/** The [waiting] videos to check again with this check's [polled] channels, leaving out ones too old to still be news. */
internal fun waitingEntries(
    waiting: List<WaitingVideo>,
    polled: List<ChannelSubscription>,
    now: Long,
): List<CheckedEntry> {
    val channels = polled.associateBy { it.channelId }
    return waiting
        .filter { now - it.sinceMs < INBOX_WINDOW_MS }
        .mapNotNull { video -> channels[video.channelId]?.let { video.toEntry(belled = it.isNotificationEnabled) } }
}
