package io.github.aedev.flow.notification

import io.github.aedev.flow.data.local.ChannelSubscription

/** How long an alert waits for YouTube to say what its video is before it goes out as an upload. */
private const val MAX_WAIT_MS = 24L * 60L * 60L * 1000L

/** A video the channel's feed lists as new since the last check, before anything is done with it. */
internal data class CheckedEntry(
    val channelId: String,
    val belled: Boolean,
    val isShort: Boolean,
    val video: SubscriptionNotifications.NewVideoEntry,
    /** When a check first got no answer about it, for one kept from an earlier check. */
    val waitingSinceMs: Long? = null,
)

/** What one background subscription check polls, and what it does with each new video it finds. */
internal data class SubscriptionCheckPlan(
    val alertsWanted: Boolean,
    val announceReelsInFeed: Boolean,
    val notifyShorts: Boolean,
    val notifyScheduled: Boolean = true,
    val mutedShorts: Set<String> = emptySet(),
    val mutedLive: Set<String> = emptySet(),
    val autoDownloadEnabled: Boolean = false,
    val autoChannels: Set<String> = emptySet(),
    val includeShorts: Boolean = false,
) {
    fun channelsToPoll(subscriptions: List<ChannelSubscription>): List<ChannelSubscription> =
        subscriptions.filter { (alertsWanted && it.isNotificationEnabled) || autoDownloads(it.channelId) }

    fun alert(entry: CheckedEntry): Boolean =
        entry.belled &&
            alertsWanted &&
            !(entry.isShort && entry.channelId in mutedShorts) &&
            SubscriptionNotificationPolicy.shouldAnnounce(
                videoId = entry.video.videoId,
                reelVideoIds = if (entry.isShort) setOf(entry.video.videoId) else emptySet(),
                announceReelsInFeed = announceReelsInFeed,
                notifyShorts = notifyShorts,
            )

    /** Whether the channel's bell covers a video [alert] let through, now that the lookup says if it [isStream]. */
    fun covers(
        entry: CheckedEntry,
        isStream: Boolean,
    ): Boolean = !isStream || entry.channelId !in mutedLive

    /**
     * The [alerts] to keep for the next check: YouTube gave no answer about them ([answered] lists the
     * ones it did), and the viewer's settings leave out some of what they could be.
     */
    fun waiting(
        alerts: List<CheckedEntry>,
        answered: Set<String>,
        now: Long,
    ): List<CheckedEntry> =
        alerts
            .filterNot { it.video.videoId in answered }
            .groupBy { it.video.videoId }
            .values
            .filter { listings -> listings.all { dependsOnKind(it) && now - (it.waitingSinceMs ?: now) < MAX_WAIT_MS } }
            .flatten()

    private fun dependsOnKind(entry: CheckedEntry): Boolean = !entry.isShort && (!notifyScheduled || entry.channelId in mutedLive)

    /** Whether a video [alert] let through is announced now that its [kind] is known. */
    fun announces(kind: NewVideoKind): Boolean = notifyScheduled || (kind != NewVideoKind.UpcomingStream && kind.startsAtMs == null)

    /**
     * The alert to send when [video] starts, for one [announces] held back. The channel's pointer moves
     * past it, so no later check would find it again.
     */
    fun startAlert(
        channelId: String,
        video: SubscriptionNotifications.NewVideoEntry,
    ): UpcomingReminder? =
        video.kind.startsAtMs?.takeUnless { announces(video.kind) }?.let { startMs ->
            UpcomingReminder(
                videoId = video.videoId,
                releaseTimeMs = startMs,
                title = video.videoTitle,
                channelName = video.channelName,
                thumbnailUrl = video.thumbnailUrl,
                bellChannelId = channelId,
                isStream = video.kind is NewVideoKind.ScheduledStream,
            )
        }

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
