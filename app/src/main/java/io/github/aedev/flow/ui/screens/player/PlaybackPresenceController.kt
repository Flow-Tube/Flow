package io.github.aedev.flow.ui.screens.player

import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.video.SavedVideoQueue
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.service.MusicServiceState
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Where playback is shown: the mini player a launch restores, the media notification a start arms,
 * the move into background playback and the return to the screen.
 *
 * Nothing here starts or resolves a load — the restored session hands back to [resumePlayback] for
 * that, so the one path that begins playback stays the ViewModel's.
 */
internal class PlaybackPresenceController(
    private val uiState: MutableStateFlow<VideoPlayerUiState>,
    private val playerManager: EnhancedPlayerManager,
    private val playerPreferences: PlayerPreferences,
    private val viewHistory: ViewHistory,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val resumePlayback: (Video) -> Unit,
    private val savedQueue: suspend () -> SavedVideoQueue?,
    private val resumeQueue: (SavedVideoQueue) -> Unit,
) {
    // The queue the restored video was playing in, so resuming it carries on with the rest.
    private var restoredQueue: SavedVideoQueue? = null

    // What the restored mini player shows, so closing it hides that entry and not whatever is current by then.
    private var restoredEntry: String? = null

    private val _fullscreenOpen = MutableStateFlow<String?>(null)

    /**
     * The video the viewer just opened that the player takes to fullscreen once its sheet is up. It
     * is held until the screen applies it, because the screen is not composed yet when a first
     * video is opened.
     */
    val fullscreenOpen: StateFlow<String?> = _fullscreenOpen.asStateFlow()

    fun armFullscreenOpen(videoId: String?) {
        _fullscreenOpen.value = videoId
    }

    fun consumeFullscreenOpen(videoId: String) {
        _fullscreenOpen.compareAndSet(videoId, null)
    }

    /** Brings the last queue or unfinished video back as a mini player, unless music already owns it. */
    fun restoreLastWatchedSession() {
        scope.launch {
            if (!playerPreferences.miniPlayerContinueWatchingEnabled.first()) return@launch
            if (EnhancedMusicPlayerManager.currentTrack.value != null || MusicServiceState.isRunning) return@launch
            val session = withContext(ioDispatcher) { sessionToRestore() } ?: return@launch
            val dismissed = playerPreferences.continueWatchingDismissed.first()
            if (RestorePopupPolicy.isDismissed(dismissed, session.video.id, session.positionMs)) return@launch
            if (uiState.value.cachedVideo != null) return@launch
            restoredEntry = RestorePopupPolicy.dismissKey(session.video.id, session.positionMs)
            restoredQueue = session.queue
            uiState.update { it.copy(cachedVideo = session.video, isRestoredSession = true) }
        }
    }

    private suspend fun sessionToRestore(): RestoredSession? {
        val queue = savedQueue()
        val queued = queue?.videos?.getOrNull(queue.index)
        return RestoredSessionPolicy.choose(
            queue = queue,
            queueProgress = queued?.let { viewHistory.getWatchProgress(it.id) },
            lastUnfinished = viewHistory.getLatestUnfinishedVideo(),
        )
    }

    /** The media notification every playback start arms, with the one title fallback it uses. */
    fun armNotificationFor(video: Video) =
        playerManager.startBackgroundService(
            videoId = video.id,
            title = video.title.ifEmpty { "Flow Player" },
            channel = video.channelName,
            thumbnail = video.thumbnailUrl,
        )

    /**
     * Called when the user interacts with the restored-session mini player (taps play
     * or expands the sheet). Starts loading streams and transitions to active playback.
     * @param stayMini if true, the player will keep playing in mini mode (don't auto-expand)
     */
    fun resumeRestoredSession(stayMini: Boolean) {
        val video = uiState.value.cachedVideo ?: return
        if (!uiState.value.isRestoredSession) return
        playerManager.holdSoundOnly(false)
        uiState.update {
            it.copy(
                isRestoredSession = false,
                resumedInMiniPlayer = stayMini,
                isBackgroundPlaybackMode = false,
            )
        }
        val queue = restoredQueue
        restoredQueue = null
        restoredEntry = null
        if (queue != null) resumeQueue(queue) else resumePlayback(video)
        armFullscreenOpen(null)
    }

    fun dismissContinueWatching() {
        val entry = restoredEntry ?: return
        restoredEntry = null
        restoredQueue = null
        scope.launch {
            playerPreferences.setContinueWatchingDismissed(entry)
        }
    }

    fun ensureNotificationServiceRunning() {
        val video = uiState.value.cachedVideo ?: return
        armNotificationFor(video)
    }

    fun clearResumedInMiniPlayer() {
        uiState.update { it.copy(resumedInMiniPlayer = false) }
    }

    /** @param explicit the Background button: playback then outlives leaving the app whatever the Background play setting says. */
    fun startBackgroundPlayback(explicit: Boolean = true) {
        if (!goSoundOnly(explicit)) return
        uiState.update {
            it.copy(
                shouldDismissPlayer = true,
                isBackgroundPlaybackMode = true,
            )
        }
    }

    /**
     * The player's headphones switch: the open player goes on as sound only, in the same session,
     * and like the Background button it keeps playing when the app is left.
     */
    fun playSoundOnlyHere() {
        if (!goSoundOnly(explicit = true)) return
        uiState.update { it.copy(isBackgroundPlaybackMode = true) }
    }

    private fun goSoundOnly(explicit: Boolean): Boolean {
        val video = uiState.value.cachedVideo ?: GlobalPlayerState.currentVideo.value ?: return false
        playerManager.startBackgroundService(
            videoId = video.id,
            title = video.title,
            channel = video.channelName,
            thumbnail = video.thumbnailUrl,
        )
        if (explicit) GlobalPlayerState.setExplicitBackgroundPlaybackActive(true)
        playerManager.holdSoundOnly(true)
        playerManager.continueVideoPlaybackInBackground()
        return true
    }

    fun showVideoPlayer() {
        GlobalPlayerState.setExplicitBackgroundPlaybackActive(false)
        playerManager.holdSoundOnly(false)
        playerManager.restoreVideoOutput()
        uiState.update {
            it.copy(
                shouldDismissPlayer = false,
                isBackgroundPlaybackMode = false,
            )
        }
    }

    fun resetDismissState() {
        uiState.update { it.copy(shouldDismissPlayer = false) }
    }
}
