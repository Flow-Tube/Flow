package io.github.aedev.flow.player.audio

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import io.github.aedev.flow.player.ResumeRewindPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Jumps a video back a few seconds when it plays again after a long enough pause (#2731). It listens
 * on the player itself, so a resume from the notification, the lock screen or a headset counts too.
 * A phone call's focus loss suppresses playback without pausing it, so that counts as a pause as well.
 */
internal class VideoResumeRewind(
    private val player: Player,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) : Player.Listener {
    var rewindMs = 0L
    var minPauseMs = 0L
    private var pausedAtMs: Long? = null

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying || player.playbackState == Player.STATE_ENDED) return
        val paused = !player.playWhenReady || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE
        if (paused && pausedAtMs == null) pausedAtMs = now()
    }

    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        if (playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) rewindIfPaused()
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE && player.playWhenReady) rewindIfPaused()
    }

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) {
        forget()
    }

    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK) forget()
    }

    /** The pause was not the viewer's, as when muting paused the video. */
    fun forget() {
        pausedAtMs = null
    }

    private fun rewindIfPaused() {
        val pausedAt = pausedAtMs ?: return
        pausedAtMs = null
        if (player.playbackState == Player.STATE_ENDED) return
        ResumeRewindPolicy
            .target(
                positionMs = player.currentPosition,
                pausedForMs = now() - pausedAt,
                rewindMs = rewindMs,
                minPauseMs = minPauseMs,
                isLive = player.isCurrentMediaItemLive,
            )?.let(player::seekTo)
    }

    companion object {
        /** Listens on [player] for as long as it lives, following the two settings while [scope] is open. */
        fun attach(
            player: Player,
            rewindSeconds: Flow<Int>,
            minPauseSeconds: Flow<Int>,
            scope: CoroutineScope,
        ): VideoResumeRewind =
            VideoResumeRewind(player).also { rewind ->
                player.addListener(rewind)
                scope.launch { rewindSeconds.collect { rewind.rewindMs = it * 1_000L } }
                scope.launch { minPauseSeconds.collect { rewind.minPauseMs = it * 1_000L } }
            }
    }
}
