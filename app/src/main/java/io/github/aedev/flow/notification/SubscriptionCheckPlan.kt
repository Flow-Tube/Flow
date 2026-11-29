package io.github.aedev.flow.notification

import io.github.aedev.flow.data.local.ChannelSubscription

/** A video the channel's feed lists as new since the last check, before anything is done with it. */
internal data class CheckedEntry(
    val channelId: String,
    val belled: Boolean,
    val isShort: Boolean,
    val video: SubscriptionNotifications.NewVideoEntry,
)

/** What one background subscription check polls, and what it does with each new video it finds. */
internal data class SubscriptionCheckPlan(
    val alertsWanted: Boolean,
    val announceReelsInFeed: Boolean,
    val notifyShorts: Boolean,
    val autoDownloadEnabled: Boolean = false,
    val autoChannels: Set<String> = emptySet(),
    val includeShorts: Boolean = false,
) {
    fun channelsToPoll(subscriptions: List<ChannelSubscription>): List<ChannelSubscription> =
        subscriptions.filter { (alertsWanted && it.isNotificationEnabled) || autoDownloads(it.channelId) }

    fun alert(entry: CheckedEntry): Boolean =
        entry.belled &&
            alertsWanted &&
            SubscriptionNotificationPolicy.shouldAnnounce(
                videoId = entry.video.videoId,
                reelVideoIds = if (entry.isShort) setOf(entry.video.videoId) else emptySet(),
                announceReelsInFeed = announceReelsInFeed,
                notifyShorts = notifyShorts,
            )

    /** Before classification; [downloadsKind] still has to pass once the video's kind is known. */
    fun download(entry: CheckedEntry): Boolean = autoDownloads(entry.channelId) && (!entry.isShort || includeShorts)

    private fun autoDownloads(channelId: String): Boolean = autoDownloadEnabled && channelId in autoChannels

    companion object {
        /** Only a finished upload is saved; a stream, a premiere or a lookup that failed is not. */
        fun downloadsKind(
            kind: NewVideoKind,
            lookedUp: Boolean,
        ): Boolean = lookedUp && kind == NewVideoKind.Upload
    }
}
