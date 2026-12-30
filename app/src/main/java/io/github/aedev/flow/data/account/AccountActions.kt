package io.github.aedev.flow.data.account

/** What kind of watch a progress report is about. */
enum class WatchKind {
    VIDEO,
    SHORT,

    /** A stream still on air, which has no place to go on from. */
    LIVE,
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
    /** [music] is a song rated in Flow's music player, which goes to the account's YouTube Music. */
    fun onVideoRated(
        videoId: String,
        rating: VideoRating,
        music: Boolean = false,
    )

    /**
     * The viewer liked or unliked several videos from a list, or took that back; each id with whether it is a song's like.
     * They are sent one after another.
     */
    fun onLikesChanged(
        videos: Map<String, Boolean>,
        liked: Boolean,
    ) = videos.forEach { (id, music) -> onVideoRated(id, if (liked) VideoRating.LIKE else VideoRating.NONE, music) }

    /**
     * [music] is an artist followed from Flow's music pages, which goes to the account's YouTube Music. [flowChannelId] is
     * the channel Flow keeps the follow under, when the artist page names another one ([channelId]) to subscribe to.
     */
    fun onSubscriptionChanged(
        channelId: String,
        subscribed: Boolean,
        music: Boolean = false,
        flowChannelId: String = channelId,
    )

    /** The viewer said a video is not for them, or took that back. */
    fun onNotInterested(
        videoId: String,
        undone: Boolean = false,
    ) {}

    /** The viewer hid [channelId] from its video [videoId]. */
    fun onChannelHidden(
        videoId: String,
        channelId: String,
    ) {}

    /** The viewer took back hiding [channelId]. */
    fun onChannelShown(channelId: String) {}

    /** The viewer asked to be told when the premiere or stream [videoId] starts, or no longer. */
    fun onReminderChanged(
        videoId: String,
        wanted: Boolean,
    ) {}

    /** The viewer has watched [videoId] up to [positionMs]; called every few seconds while it plays. */
    fun onWatchProgress(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
        kind: WatchKind = WatchKind.VIDEO,
    )

    /** The viewer paused [videoId] at [positionMs]. */
    fun onWatchPaused(
        videoId: String,
        positionMs: Long,
    ) {}

    /** The player left [videoId]; [positionMs] is null when it already plays something else. */
    fun onWatchClosed(
        videoId: String,
        positionMs: Long?,
    ) {}

    /** A listen of a song began playing; [positionOf] reads how far into it the player is, or null once another one plays. */
    fun onSongStarted(
        videoId: String,
        positionOf: () -> Long?,
    )
}
