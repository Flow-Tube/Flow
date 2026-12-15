package io.github.aedev.flow.player.crossfade

import android.os.Handler
import androidx.media3.exoplayer.ExoPlayer

/**
 * Closes a crossfade's tail in two steps, so its audio track never goes away in the same moment the
 * session comes up to full volume (#2450): the tail is paused first, which stops its track feeding
 * the mixer, and released [RELEASE_DELAY_MS] later. A tail cut off by a cancelled seek stops posting
 * codec events before its thread goes too. Only one tail rests at a time: a new one, or the
 * crossfader going away, releases it at once.
 */
internal class TailCloser(
    private val handler: Handler,
) {
    private var resting: ExoPlayer? = null
    private val releaseStep = Runnable { releaseResting() }

    fun close(
        player: ExoPlayer,
        detail: String = "",
    ) {
        if (player === resting) return
        releaseResting()
        CrossfadeTrace.log("tail paused", "$detail vol=${CrossfadeTrace.level(player.volume)} state=${player.playbackState}".trim())
        player.pause()
        resting = player
        handler.postDelayed(releaseStep, RELEASE_DELAY_MS)
    }

    /** A new tail is starting: the resting one goes now, and the new one's audio is traced. */
    fun adopt(player: ExoPlayer) {
        releaseResting()
        CrossfadeTrace.watchAudio(player, "tail") { true }
    }

    fun releaseResting() {
        handler.removeCallbacks(releaseStep)
        val player = resting ?: return
        resting = null
        CrossfadeTrace.release(player, "rested")
    }

    private companion object {
        const val RELEASE_DELAY_MS = 1_000L
    }
}
