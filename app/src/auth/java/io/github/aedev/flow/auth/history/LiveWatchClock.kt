package io.github.aedev.flow.auth.history

/**
 * How long the live stream now open has played, from the calls that come at least every [MAX_GAP_MS] while it does. A
 * stream's own position says nothing: it can start hours in, and stand still at the live edge.
 */
internal class LiveWatchClock {
    private var videoId: String? = null
    private var lastMs = 0L
    private var playedMs = 0L

    @Synchronized
    fun played(
        videoId: String,
        nowMs: Long,
    ): Long {
        if (videoId != this.videoId) {
            this.videoId = videoId
            playedMs = 0L
        } else {
            (nowMs - lastMs).takeIf { it <= MAX_GAP_MS }?.let { playedMs += it }
        }
        lastMs = nowMs
        return playedMs
    }

    private companion object {
        const val MAX_GAP_MS = 11_000L
    }
}
