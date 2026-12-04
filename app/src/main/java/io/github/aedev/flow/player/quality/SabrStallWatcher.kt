package io.github.aedev.flow.player.quality

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Decides when a SABR session that plays alone has stalled long enough to drop its quality. Such a
 * session has no adaptive track selection, so on a line slower than its rendition it buffers again
 * every few seconds where the direct streams would have stepped down. Measured 2026-12-04 on a
 * ~2 Mbps line: 1080p H.264 stalled repeatedly and then stopped for minutes, while Auto on the
 * direct streams settled at 360p to 720p.
 *
 * Before the first frame a stall has to last much longer: a new session waits out a backoff GVS asks
 * for (about 5 s, measured 2026-12-04) and then its first segment, which took up to 12 s at 1080p on
 * a ~1 Mbps line. A start that outlasts that is a rendition the line cannot carry: at about 27 KB/s
 * one 1080p segment took 33 s, and without a drop the video never started. A stall soon after a seek
 * or a load is still the buffer refilling, so both start a grace period. A quality the viewer chose
 * is never overridden.
 */
internal class SabrStallWatcher(
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
) {
    private var job: Job? = null
    private var settledAfterMs = 0L
    private var playing = false

    /** The viewer picked a quality for this video; stalls no longer change it. */
    var pinned = false

    fun onStreamsLoaded() {
        stop()
        pinned = false
        playing = false
        holdOff(LOAD_GRACE_MS)
    }

    fun onSeek() {
        playing = false
        holdOff(SEEK_GRACE_MS)
    }

    fun onReady() {
        stop()
        playing = true
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /**
     * Playback is buffering: while [stalled] holds, [downshift] is called once the stall has lasted
     * [STALL_MS], or [START_STALL_MS] before playback has started, outside any grace period. It
     * answers whether it switched, which starts a new grace.
     */
    fun onBuffering(
        stalled: () -> Boolean,
        downshift: () -> Boolean,
    ) {
        if (pinned || job?.isActive == true) return
        val startedMs = nowMs()
        val limitMs = if (playing) STALL_MS else START_STALL_MS
        job =
            scope.launch {
                while (stalled()) {
                    val now = nowMs()
                    if (now - startedMs >= limitMs && now >= settledAfterMs) {
                        if (downshift()) {
                            playing = false
                            holdOff(SWITCH_GRACE_MS)
                        }
                        return@launch
                    }
                    delay(POLL_MS)
                }
            }
    }

    private fun holdOff(ms: Long) {
        settledAfterMs = maxOf(settledAfterMs, nowMs() + ms)
    }

    private companion object {
        const val STALL_MS = 3_000L
        const val START_STALL_MS = 20_000L
        const val POLL_MS = 500L
        const val LOAD_GRACE_MS = 10_000L
        const val SEEK_GRACE_MS = 6_000L
        const val SWITCH_GRACE_MS = 15_000L
    }
}
