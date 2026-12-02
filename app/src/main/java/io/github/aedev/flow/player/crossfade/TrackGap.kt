package io.github.aedev.flow.player.crossfade

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** When a pause goes between two songs (#2291). */
internal object TrackGapPolicy {
    val DURATIONS_MS: List<Long> = listOf(0L, 1_000L, 2_000L, 3_000L, 5_000L, 8_000L, 10_000L, 15_000L)

    data class Settings(
        val gapMs: Long = 0L,
        val keepAlbumsGapless: Boolean = true,
        val crossfading: Boolean = false,
    )

    data class Moment(
        val hasNext: Boolean,
        val repeatsOne: Boolean,
        val pausesAtEndOfSong: Boolean,
        val nextIsSameAlbum: Boolean,
    )

    /**
     * Whether the end of the current song waits [Settings.gapMs] before the next. Never with a
     * crossfade, which overlaps the songs instead; never into a repeat of the same song; never when
     * the sleep timer stops at the end of this song; and never inside an album played in order
     * while albums are kept gapless.
     */
    fun pausesBeforeNext(
        settings: Settings,
        moment: Moment,
    ): Boolean =
        settings.gapMs > 0L &&
            !settings.crossfading &&
            moment.hasNext &&
            !moment.repeatsOne &&
            !moment.pausesAtEndOfSong &&
            !(settings.keepAlbumsGapless && moment.nextIsSameAlbum)
}

/**
 * Puts the chosen pause between songs. Media3 pauses the player at the end of the song
 * ([ExoPlayer.setPauseAtEndOfMediaItems]), and resuming after the gap moves on to the next song, so
 * the next song still loads and buffers as it does without a gap. Armed per song, since the next song
 * decides whether there is a gap at all.
 *
 * [onWaitingChanged] tells the service the gap is playback rather than a pause, so it is not stopped
 * as idle partway through.
 */
@OptIn(UnstableApi::class)
internal class TrackGap(
    private val player: ExoPlayer,
    private val moment: () -> TrackGapPolicy.Moment,
    private val onWaitingChanged: () -> Unit,
) {
    private val handler = Handler(player.applicationLooper)

    var settings = TrackGapPolicy.Settings()
        set(value) {
            if (field == value) return
            field = value
            arm()
        }

    /** True from the end of a song until the next one starts. */
    var waiting = false
        private set(value) {
            if (field == value) return
            field = value
            onWaitingChanged()
        }

    private val resume = Runnable { endGap(play = true) }

    private val listener =
        object : Player.Listener {
            override fun onPlayWhenReadyChanged(
                playWhenReady: Boolean,
                reason: Int,
            ) {
                when {
                    playWhenReady -> endGap(play = false)
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && player.pauseAtEndOfMediaItems -> startGap()
                }
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                // A skip during the gap means the listener wants the next song now.
                if (waiting) endGap(play = true)
                arm()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (waiting && reason == Player.DISCONTINUITY_REASON_SEEK) endGap(play = true)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_IDLE) endGap(play = false)
            }

            override fun onTimelineChanged(
                timeline: Timeline,
                reason: Int,
            ) = arm()

            override fun onRepeatModeChanged(repeatMode: Int) = arm()

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = arm()
        }

    fun attach() {
        player.addListener(listener)
        arm()
    }

    fun release() {
        player.removeListener(listener)
        handler.removeCallbacks(resume)
        waiting = false
        player.pauseAtEndOfMediaItems = false
    }

    private fun arm() {
        val armed = TrackGapPolicy.pausesBeforeNext(settings, moment())
        if (player.pauseAtEndOfMediaItems != armed) player.pauseAtEndOfMediaItems = armed
    }

    /**
     * Checked again at the end of the song: a sleep timer set to stop after it, or a crossfade turned on
     * since, plays on at once and leaves the moment to them as without a gap.
     */
    private fun startGap() {
        if (!TrackGapPolicy.pausesBeforeNext(settings, moment())) {
            player.play()
            return
        }
        waiting = true
        handler.removeCallbacks(resume)
        handler.postDelayed(resume, settings.gapMs)
    }

    private fun endGap(play: Boolean) {
        if (!waiting) return
        handler.removeCallbacks(resume)
        waiting = false
        if (play) player.play()
    }
}
