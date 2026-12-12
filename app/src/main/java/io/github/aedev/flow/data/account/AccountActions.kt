package io.github.aedev.flow.data.account

/** What kind of watch a progress report is about. */
enum class WatchKind {
    VIDEO,
    SHORT,
}

/** How the viewer rated a video, as a change to mirror. */
enum class VideoRating {
    LIKE,
    DISLIKE,
    NONE,
}

/**
 * The viewer's own like and subscription changes, which a build with sign-in can mirror to the account: one call per
 * change the viewer makes. Imports, restores and device sync never come through here, so nothing is ever pushed in
 * bulk. Every other build binds none.
 */
interface AccountActions {
    fun onVideoRated(
        videoId: String,
        rating: VideoRating,
    )

    fun onSubscriptionChanged(
        channelId: String,
        subscribed: Boolean,
    )

    /** The viewer has watched [videoId] up to [positionMs]; called every few seconds while it plays. */
    fun onWatchProgress(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
        kind: WatchKind = WatchKind.VIDEO,
    )

    /** A song started; [positionOf] reads how far into it the player is, or null once another one plays. */
    fun onSongStarted(
        videoId: String,
        positionOf: () -> Long?,
    )
}
