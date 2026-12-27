package io.github.aedev.flow.player.stream

import android.os.SystemClock
import android.util.Log
import io.github.aedev.flow.player.error.PlayerDiagnostics
import java.util.Locale

/** What was playing, and over what, at the moment a video stopped to buffer. */
data class StallSnapshot(
    val positionMs: Long,
    val bufferedAheadMs: Long,
    val height: Int,
    val codec: String,
    val client: String,
    val bitsPerSecond: Long,
    val network: String,
)

/**
 * One diagnostics line each time a video that was playing stops to buffer, so a report about lag
 * says how long it waited, on which stream and on what connection (#2987). Opening a video, a seek
 * and a reload also buffer, and none of them counts. Live streams have a log of their own.
 */
class VideoStallLog(
    private val snapshot: () -> StallSnapshot,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val emit: (String) -> Unit = { line ->
        Log.w(TAG, line)
        PlayerDiagnostics.logWarning(TAG, line)
    },
) {
    private class Stall(
        val atMs: Long,
        val snapshot: StallSnapshot,
    )

    private var videoId: String? = null
    private var hasPlayed = false
    private var lastSeekAtMs: Long? = null
    private var stall: Stall? = null
    private var lines = 0

    /** A new source for [videoId]. [playing] when it was preloaded and plays on without buffering first. */
    fun start(
        videoId: String?,
        playing: Boolean = false,
    ) {
        finish(if (videoId == this.videoId) "reloaded" else "left")
        this.videoId = videoId
        hasPlayed = playing
        lastSeekAtMs = null
    }

    fun stop() = start(videoId = null)

    fun onSeek() {
        finish("seeked")
        lastSeekAtMs = now()
    }

    fun onBuffering() {
        if (videoId == null || !hasPlayed || stall != null) return
        if (lastSeekAtMs?.let { now() - it < SEEK_GRACE_MS } == true) return
        stall = Stall(now(), snapshot())
    }

    fun onReady() {
        hasPlayed = true
        finish("resumed")
    }

    private fun finish(end: String) {
        val stalled = stall ?: return
        stall = null
        if (lines >= MAX_LINES) return
        lines++
        val was = stalled.snapshot
        emit(
            String.format(
                Locale.US,
                "stall %.1fs %s video=%s at=%ds %dp %s client=%s ahead=%.1fs %.1fMbps net=%s",
                (now() - stalled.atMs) / 1_000f,
                end,
                videoId,
                was.positionMs / 1_000,
                was.height,
                was.codec,
                was.client,
                was.bufferedAheadMs / 1_000f,
                was.bitsPerSecond / 1_000_000f,
                was.network,
            ),
        )
    }

    private companion object {
        const val TAG = "VideoStall"
        const val SEEK_GRACE_MS = 5_000L
        const val MAX_LINES = 30
    }
}
