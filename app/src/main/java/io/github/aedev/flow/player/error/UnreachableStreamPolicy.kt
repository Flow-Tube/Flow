package io.github.aedev.flow.player.error

/**
 * What the player does when none of a video's servers can be reached while the network works (#2965):
 * reload the streams once, fetch fresh links once, then stop with an error instead of loading for
 * ever. Playback moving on by [PROGRESS_MS] since the last failure starts the count over.
 */
internal class UnreachableStreamPolicy {
    enum class Decision { RELOAD, FRESH_LINKS, GIVE_UP }

    private var videoId: String? = null
    private var failures = 0
    private var failedAtMs = 0L

    fun onUnreachable(
        videoId: String?,
        positionMs: Long,
    ): Decision {
        if (videoId != this.videoId || positionMs - failedAtMs >= PROGRESS_MS) failures = 0
        this.videoId = videoId
        failedAtMs = positionMs
        failures++
        return when (failures) {
            1 -> Decision.RELOAD
            2 -> Decision.FRESH_LINKS
            else -> Decision.GIVE_UP
        }
    }

    fun hasGivenUpOn(videoId: String?): Boolean = videoId == this.videoId && failures > FAILURES_BEFORE_GIVING_UP

    /** Another video, or the viewer asked for this one again. */
    fun reset() {
        videoId = null
        failures = 0
        failedAtMs = 0L
    }

    fun onVideoLoaded(videoId: String) {
        if (videoId != this.videoId) reset()
    }

    private companion object {
        const val FAILURES_BEFORE_GIVING_UP = 2
        const val PROGRESS_MS = 10_000L
    }
}
