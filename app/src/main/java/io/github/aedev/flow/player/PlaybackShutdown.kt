package io.github.aedev.flow.player

import android.content.Context
import io.github.aedev.flow.service.HeadphoneResume
import io.github.aedev.flow.service.MusicServiceState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Ends both players the way closing them yourself does, so their services stop and their
 * notifications go. It holds no Activity, so it works however the timer was set and whether or not
 * a screen is still open.
 */
internal object PlaybackShutdown {
    private const val MUSIC_STOP_TIMEOUT_MS = 3_000L

    /**
     * Before a profile switch or Close app ends the process: waits until the music service has stopped, so it saves
     * its listen session and is not restarted sticky. Android Auto can keep it bound, hence the cap.
     */
    suspend fun stopForSwitch(context: Context) {
        stopVideo(context)
        EnhancedMusicPlayerManager.stopForProfileSwitch()
        withTimeoutOrNull(MUSIC_STOP_TIMEOUT_MS) { MusicServiceState.running.first { !it } }
    }

    /** Close on the video's media card, with or without a screen open. The queue is kept, as when the mini player closes. */
    fun closeVideo() {
        GlobalPlayerState.requestDismissIfShown()
        val player = EnhancedPlayerManager.getInstance()
        player.stop()
        player.stopBackgroundService()
    }

    private fun stopVideo(context: Context) {
        HeadphoneResume.closed(context)
        EnhancedPlayerManager.getInstance().stopBackgroundService()
        GlobalPlayerState.release()
    }
}
