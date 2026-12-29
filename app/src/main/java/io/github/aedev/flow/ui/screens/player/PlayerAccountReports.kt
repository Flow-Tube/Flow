package io.github.aedev.flow.ui.screens.player

import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.account.WatchKind
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.player.EnhancedPlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/** Tells the signed-in account, when there is one, what the player screen plays and where it is left. */
internal class PlayerAccountReports(
    private val account: AccountActions?,
    private val playerManager: EnhancedPlayerManager,
    private val scope: CoroutineScope,
) {
    fun reportPauses() {
        val account = account ?: return
        var playing: String? = null
        playerManager.playerState
            .onEach { state ->
                val paused = playing?.takeIf { it == state.currentVideoId && !state.playWhenReady }
                playing = state.currentVideoId?.takeIf { state.playWhenReady }
                if (paused != null) account.onWatchPaused(paused, playerManager.getCurrentPosition())
            }.launchIn(scope)
    }

    fun onProgress(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
        isShort: Boolean,
    ) {
        if (!isShort && !LocalMediaIds.isLocal(videoId)) account?.onWatchProgress(videoId, positionMs, durationMs)
    }

    fun onLive(
        videoId: String,
        positionMs: Long,
    ) {
        account?.onWatchProgress(videoId, positionMs, durationMs = 0L, WatchKind.LIVE)
    }

    /** The screen let go of [videoId]: the account keeps where it was left, not where it was last reported. */
    fun onClosed(
        videoId: String,
        positionMs: Long,
    ) {
        val belongs = positionBelongsTo(videoId, playerManager.playerState.value.currentVideoId)
        account?.onWatchClosed(videoId, positionMs.takeIf { belongs })
    }
}
