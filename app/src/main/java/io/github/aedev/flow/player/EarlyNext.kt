package io.github.aedev.flow.player

/**
 * A Next pressed on the last song while the radio still had nothing to play after it. It counts only
 * for that song and only for a short while, so songs that arrive much later never cut it off.
 */
internal data class EarlyNext(
    val songId: String,
    val pressedAtMs: Long,
) {
    fun stillWanted(
        currentId: String?,
        nowMs: Long,
    ): Boolean = currentId == songId && nowMs - pressedAtMs in 0..MAX_WAIT_MS

    companion object {
        /** A little longer than the radio waits for one page of songs. */
        const val MAX_WAIT_MS = 20_000L
    }
}
