package io.github.aedev.flow.player

/** Where a video picks up after a pause: a little earlier, so the viewer has the context back (#2731). */
internal object ResumeRewindPolicy {
    /** The position to seek to, or null to carry on where it stopped. */
    fun target(
        positionMs: Long,
        pausedForMs: Long,
        rewindMs: Long,
        minPauseMs: Long,
        isLive: Boolean,
    ): Long? {
        if (rewindMs <= 0L || isLive || pausedForMs < minPauseMs) return null
        return (positionMs - rewindMs).coerceAtLeast(0L)
    }
}
