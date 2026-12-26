package io.github.aedev.flow.player.audio

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test

class VideoResumeRewindTest {
    private val player = mockk<Player>(relaxed = true)
    private var nowMs = 0L
    private val rewind = VideoResumeRewind(player) { nowMs }

    private var playWhenReady = true
    private var suppression = Player.PLAYBACK_SUPPRESSION_REASON_NONE

    @Before
    fun setUp() {
        rewind.rewindMs = 10_000L
        rewind.minPauseMs = 30_000L
        every { player.playWhenReady } answers { playWhenReady }
        every { player.playbackSuppressionReason } answers { suppression }
        every { player.playbackState } returns Player.STATE_READY
        every { player.currentPosition } returns 120_000L
        every { player.isCurrentMediaItemLive } returns false
    }

    private fun pause() {
        playWhenReady = false
        rewind.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        rewind.onIsPlayingChanged(false)
    }

    private fun play() {
        playWhenReady = true
        rewind.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
    }

    @Test
    fun `playing again after a long pause jumps back`() {
        pause()
        nowMs = 40_000L
        play()

        verify(exactly = 1) { player.seekTo(110_000L) }
    }

    @Test
    fun `a short pause does not jump`() {
        pause()
        nowMs = 5_000L
        play()

        verify(exactly = 0) { player.seekTo(any<Long>()) }
    }

    @Test
    fun `a phone call counts as a pause`() {
        suppression = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
        rewind.onPlaybackSuppressionReasonChanged(suppression)
        rewind.onIsPlayingChanged(false)
        nowMs = 60_000L
        suppression = Player.PLAYBACK_SUPPRESSION_REASON_NONE
        rewind.onPlaybackSuppressionReasonChanged(suppression)

        verify(exactly = 1) { player.seekTo(110_000L) }
    }

    @Test
    fun `buffering is not a pause`() {
        rewind.onIsPlayingChanged(false)
        nowMs = 60_000L
        rewind.onIsPlayingChanged(true)
        play()

        verify(exactly = 0) { player.seekTo(any<Long>()) }
    }

    @Test
    fun `a pause from muting, a seek while paused and a new video each cancel the jump`() {
        pause()
        rewind.forget()
        nowMs = 60_000L
        play()

        pause()
        rewind.onPositionDiscontinuity(mockk(), mockk(), Player.DISCONTINUITY_REASON_SEEK)
        nowMs = 120_000L
        play()

        pause()
        rewind.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        nowMs = 180_000L
        play()

        verify(exactly = 0) { player.seekTo(any<Long>()) }
    }

    @Test
    fun `a jump happens once per pause`() {
        pause()
        nowMs = 40_000L
        play()
        rewind.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)

        verify(exactly = 1) { player.seekTo(any<Long>()) }
    }
}
