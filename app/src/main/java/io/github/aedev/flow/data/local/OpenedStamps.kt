package io.github.aedev.flow.data.local

/**
 * When Flow last played the video being opened. Opening a video stamps its history row with the time of the open,
 * so the row alone cannot tell an open from a watch; this keeps the row's time from before the open until Flow saves
 * progress of its own for the video.
 */
internal class OpenedStamps {
    private class Opened(
        val videoId: String,
        val playedAtMs: Long?,
    )

    @Volatile private var last: Opened? = null

    /** [videoId] is being opened; [recordAtMs] reads its row's time before the open stamps it, null with no row. */
    suspend fun opening(
        videoId: String,
        recordAtMs: suspend () -> Long?,
    ) {
        if (last?.videoId != videoId) last = Opened(videoId, recordAtMs())
    }

    /** Flow saved progress of [videoId], so its row now tells a watch of Flow's own. */
    fun played(videoId: String) {
        if (last?.videoId == videoId) last = null
    }

    /** When Flow last played [videoId]: its row's time [recordAtMs], or the time before an open stamped it. */
    fun playedAtMs(
        videoId: String,
        recordAtMs: Long?,
    ): Long? {
        val opened = last?.takeIf { it.videoId == videoId } ?: return recordAtMs
        return opened.playedAtMs
    }
}
