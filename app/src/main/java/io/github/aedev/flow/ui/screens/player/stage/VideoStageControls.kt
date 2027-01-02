package io.github.aedev.flow.ui.screens.player.stage

import android.widget.Toast
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.aedev.flow.R
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.PictureInPictureHelper
import io.github.aedev.flow.player.SleepTimerManager
import io.github.aedev.flow.player.dlna.DlnaCastManager
import io.github.aedev.flow.ui.components.videoplayer.controls.PlayerControlActions
import io.github.aedev.flow.ui.components.videoplayer.controls.PlayerControlsOverlay
import io.github.aedev.flow.ui.components.videoplayer.controls.PlayerControlsUiState
import io.github.aedev.flow.ui.components.videoplayer.controls.resolvePlayerQualityLabel
import io.github.aedev.flow.ui.components.videoplayer.fadedOutByCollapse
import io.github.aedev.flow.ui.components.videoplayer.motion.BODY_CONTENT_MAX_EXPAND_FRACTION
import io.github.aedev.flow.ui.components.videoplayer.overlay.AutoplayCountdownOverlay
import io.github.aedev.flow.ui.components.videoplayer.settings.PlayerSettingsPage
import io.github.aedev.flow.ui.screens.player.content.PlayerSaveShareSheets
import io.github.aedev.flow.ui.screens.player.content.rememberPlayerSaveShareState
import io.github.aedev.flow.ui.screens.player.content.rememberPlayerShare
import io.github.aedev.flow.ui.screens.player.content.rememberResolvedVideoTitle
import io.github.aedev.flow.ui.screens.player.saveVideoFrame
import io.github.aedev.flow.ui.screens.player.state.PlayerSheet
import io.github.aedev.flow.ui.screens.player.state.SubtitleSelection
import io.github.aedev.flow.ui.screens.player.state.hasVisibleQueue
import io.github.aedev.flow.ui.screens.player.state.seekBarCommentMarks
import io.github.aedev.flow.ui.utils.rememberIsInSplitOrFreeformWindow
import kotlinx.coroutines.flow.flowOf

/** The transport controls the expanded player mounts once its surfaces are at rest. */
@UnstableApi
@Composable
internal fun BoxScope.VideoStageControls(
    session: VideoPlayerStageSession,
    collapseFraction: () -> Float,
    videoAspectRatio: Float,
    resizeMode: Int,
    canGoPrevious: Boolean,
    isCommentsAvailable: Boolean,
    canUseFullscreenSidePanel: Boolean,
    showRemainingTime: Boolean,
    onToggleRemainingTime: () -> Unit,
    rememberSubtitleLanguage: (String) -> Unit,
    onSbSubmitClick: () -> Unit,
    onCastClick: () -> Unit,
) {
    val video = session.video
    val context = session.context
    val activity = session.activity
    val screenState = session.screenState
    val playerState = session.playerState
    val playerUiState = session.uiState
    // In a side panel's first frame the stage is already scaled up to fill the window, so the controls
    // go in that frame instead of fading out at the wrong size. A later tap shows them as usual.
    val sidePanelOpen =
        canUseFullscreenSidePanel && SidePanelSheets(screenState, playerUiState.isLiveChatAvailable, session.prefs.commentsEnabled).any
    val sidePanelWasOpen = remember { booleanArrayOf(sidePanelOpen) }
    val sidePanelOpening = sidePanelOpen && !sidePanelWasOpen[0]
    SideEffect { sidePanelWasOpen[0] = sidePanelOpen }
    val playerViewModel = session.viewModel
    val playerSheetState = session.sheetState
    val prefs = session.prefs
    val pipPreferences = session.pipPreferences

    // Mirrors the orientation FullscreenEffect is about to request, rather than the orientation the
    // window currently has: entering fullscreen on a landscape video rotates the activity, and
    // reading the live configuration would render one portrait frame before it turned. The drag
    // gesture sets isFullscreenPortrait and pins PORTRAIT; a vertical video gets SENSOR_PORTRAIT and
    // stays upright either way, which is why the fullscreen button used to land a short in the
    // landscape layout.
    val configuration = LocalConfiguration.current
    // A split-screen or freeform window never turns, so fullscreen there follows the window's shape.
    val windowShared = rememberIsInSplitOrFreeformWindow()
    val tabletop = session.tabletop
    val isPortraitFullscreenLayout =
        tabletop?.portraitControls ?: usesPortraitFullscreenLayout(
            isFullscreen = session.isFullscreenShown,
            isFullscreenPortrait = screenState.isFullscreenPortrait,
            videoAspectRatio = videoAspectRatio,
            orientationRequestIgnored = windowShared || context.orientationRequestIgnored(configuration),
            windowIsPortrait = configuration.screenHeightDp > configuration.screenWidthDp,
        )

    // Buffered position advances on every position poll; quantised to 1% so
    // this scope recomposes on visible steps only.
    val bufferedFraction by remember(screenState) {
        derivedStateOf {
            val duration = screenState.duration
            val quantised =
                if (duration > 0) {
                    (screenState.bufferedPosition * 100L / duration).toInt() / 100f
                } else {
                    0f
                }
            quantised.coerceIn(0f, 1f)
        }
    }
    val playerManager = EnhancedPlayerManager.getInstance()
    val sponsorSegments by playerManager.sponsorSegments.collectAsState()
    val sponsorBlockOffForVideo by playerManager.sponsorBlockOffForVideo.collectAsState()
    val isLive = playerUiState.isLive
    val saveShare = rememberPlayerSaveShareState(video.id)
    val combineShare by playerViewModel.combineShareActions.collectAsStateWithLifecycle()
    val share = rememberPlayerShare(saveShare, combineShare)
    // The row only shows in fullscreen, so the page title and the saved state are looked up there only.
    val shownTitle = if (session.isFullscreenShown) rememberResolvedVideoTitle(video, prefs.deArrowEnabled) else video.title
    val isSaved by remember(video.id, session.isFullscreenShown) {
        if (session.isFullscreenShown) playerViewModel.isVideoSavedToAnyPlaylist(video.id) else flowOf(false)
    }.collectAsStateWithLifecycle(initialValue = false)
    val controlsState =
        PlayerControlsUiState(
            isVisible = !sidePanelOpening && (session.controlsVisible || screenState.isTouchLocked),
            isPlaying = playerState.playWhenReady,
            hasEnded = playerState.hasEnded,
            isBuffering = playerState.isBuffering,
            duration = screenState.duration,
            qualityLabel =
                resolvePlayerQualityLabel(
                    currentQuality = playerState.currentQuality,
                    effectiveQuality = playerState.effectiveQuality,
                    autoLabel = context.getString(R.string.quality_auto),
                    autoWithHeightLabel =
                        context.getString(
                            R.string.quality_auto_template,
                            playerState.effectiveQuality,
                        ),
                ),
            videoTitle = video.title,
            channelName = video.channelName,
            playbackSpeed = playerState.playbackSpeed,
            resizeMode = resizeMode,
            isFullscreen = session.isFullscreenShown,
            isPortraitFullscreen = isPortraitFullscreenLayout,
            isPipSupported =
                PictureInPictureHelper.isPlayerPopupSupported(context) &&
                    pipPreferences.manualPipButtonEnabled,
            chapters = playerUiState.chapters,
            storyboard = playerUiState.storyboard,
            heatmap = playerUiState.heatmap,
            commentMarks = session.commentsUiState.seekBarCommentMarks(screenState, isLive),
            isSubtitlesEnabled = playerState.selectedSubtitleUrl != null,
            autoplayEnabled = playerUiState.autoplayEnabled,
            isLooping = playerState.isLooping,
            hasPrevious = playerState.hasPrevious || canGoPrevious,
            hasNext = playerState.hasNext || playerUiState.relatedVideos.isNotEmpty(),
            hasQueue = hasVisibleQueue(playerState.queueTitle, playerState.queueSize),
            sbSubmitEnabled = prefs.sbSubmitEnabled,
            isSponsorBlockAvailable = prefs.sponsorBlockEnabled && sponsorSegments.any { it.endTime > it.startTime },
            isSponsorBlockOffForVideo = sponsorBlockOffForVideo,
            isCasting = DlnaCastManager.isCasting,
            isSoundOnly = playerUiState.isBackgroundPlaybackMode,
            isLive = isLive,
            isSeekLocked = playerState.isSeekLocked,
            isLiveChatAvailable = playerUiState.isLiveChatAvailable,
            isCommentsAvailable = isCommentsAvailable,
            isCommentsPanelOpen = screenState.activeSheet is PlayerSheet.Comments,
            isChatPanelOpen =
                canUseFullscreenSidePanel &&
                    (
                        screenState.activeSheet == PlayerSheet.Comments(fullscreen = true) ||
                            screenState.activeSheet == PlayerSheet.LiveChat(fullscreen = true)
                    ),
            likeState = playerUiState.likeState,
            isSaved = isSaved,
            isSleepTimerActive = SleepTimerManager.isActive,
            showRemainingTime = showRemainingTime,
            isTouchLocked = screenState.isTouchLocked,
            lockModeEnabled = prefs.lockModeEnabled,
            lockOverlayRevealSignal = screenState.lockOverlayRevealSignal,
            isGestureReadoutActive =
                screenState.isSpeedBoostActive ||
                    (screenState.showZoomIndicator && !screenState.zoomIndicatorFromButton) ||
                    screenState.isSeekDragging,
            yieldsTapsToPlayer =
                screenState.isTapWindowOpen || screenState.showSeekBackAnimation || screenState.showSeekForwardAnimation,
        )
    // The session is rebuilt every composition, so these lambdas are too; they read the values the
    // host observed this frame exactly as the parameter list they replace did.
    val controlsActions =
        PlayerControlActions(
            onPlayPause = {
                screenState.onInteraction()
                if (playerState.hasEnded) {
                    EnhancedPlayerManager.getInstance().replay()
                    playerViewModel.ensureNotificationServiceRunning()
                } else if (playerState.playWhenReady) {
                    EnhancedPlayerManager.getInstance().pause()
                } else {
                    EnhancedPlayerManager.getInstance().play()
                    playerViewModel.ensureNotificationServiceRunning()
                }
            },
            onPrevious = { playerViewModel.playPrevious() },
            onNext = { playerViewModel.playNext() },
            onStepFrame = { forward -> EnhancedPlayerManager.getInstance().stepFrame(forward) },
            onBack = { playerSheetState.collapse() },
            onSettingsClick = { screenState.open(PlayerSheet.Settings()) },
            onQualityClick = { screenState.open(PlayerSheet.Settings(PlayerSettingsPage.Quality)) },
            onSpeedClick = { screenState.open(PlayerSheet.Settings(PlayerSettingsPage.Speed)) },
            onFullscreenClick = { screenState.toggleFullscreen() },
            onResizeClick = {
                screenState.onInteraction()
                screenState.cycleResizeMode(resizeMode)
            },
            onPipClick = {
                PictureInPictureHelper.requestPlayerPipMode(
                    activity = activity,
                    aspectRatio = videoAspectRatio,
                    isPlaying = playerState.isPlaying,
                )
            },
            onChapterClick = { screenState.open(PlayerSheet.Chapters) },
            onQueueClick = { screenState.open(PlayerSheet.Queue) },
            onDescriptionClick = { screenState.open(PlayerSheet.Description) },
            onSubtitleClick = {
                if (playerState.selectedSubtitleUrl != null) {
                    SubtitleSelection.disable()
                } else {
                    val enabled =
                        SubtitleSelection.enable(
                            subtitles = playerState.availableSubtitles,
                            languageTag = prefs.preferredSubtitleLanguage,
                            rememberLanguage = rememberSubtitleLanguage,
                        )
                    if (!enabled) screenState.open(PlayerSheet.Settings(PlayerSettingsPage.Subtitles))
                }
            },
            onSubtitleLongClick = { screenState.open(PlayerSheet.Settings(PlayerSettingsPage.Subtitles)) },
            onAutoplayToggle = { playerViewModel.toggleAutoplay(it) },
            onSbSubmitClick = onSbSubmitClick,
            onSponsorBlockToggle = { off ->
                playerManager.setSponsorBlockOffForVideo(off)
                val message = if (off) R.string.sb_off_for_video else R.string.sb_on_for_video
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            },
            onCastClick = onCastClick,
            onSoundOnlyToggle = { soundOnly -> if (soundOnly) playerViewModel.playSoundOnlyHere() else playerViewModel.showVideoPlayer() },
            onLiveClick = { EnhancedPlayerManager.getInstance().seekToLiveEdge(resetSpeed = true) },
            // Portrait fullscreen has no side panel, so the chat opens in the bottom sheet there.
            onLiveChatClick = {
                val liveChat = PlayerSheet.LiveChat(fullscreen = canUseFullscreenSidePanel)
                if (screenState.activeSheet == liveChat) {
                    screenState.closeSheet()
                } else {
                    screenState.open(liveChat)
                }
            },
            onCommentsClick = {
                val comments = PlayerSheet.Comments(fullscreen = canUseFullscreenSidePanel)
                if (canUseFullscreenSidePanel && screenState.activeSheet == comments) {
                    screenState.closeSheet()
                } else {
                    screenState.open(comments)
                }
            },
            onLikeClick = { playerViewModel.toggleLike(video, shownTitle) },
            onDislikeClick = { playerViewModel.toggleDislike(video.id) },
            onSaveClick = { saveShare.saveVideo = video },
            onShareClick = { share(video, shownTitle, isLive) { screenState.currentPosition / 1000L } },
            onSleepTimerClick = { screenState.open(PlayerSheet.SleepTimer) },
            onSaveFrame =
                { session.scope.saveVideoFrame(context, screenState.videoFrames, video.title) }
                    .takeIf { !playerState.showsSpherical && !playerUiState.isBackgroundPlaybackMode },
            onToggleRemainingTime = onToggleRemainingTime,
            onTouchLockToggle = {
                if (prefs.lockModeEnabled || screenState.isTouchLocked) {
                    screenState.isTouchLocked = !screenState.isTouchLocked
                    screenState.showControls = true
                    if (screenState.isTouchLocked) {
                        screenState.revealLockOverlay()
                    }
                    screenState.onInteraction()
                }
            },
            onSeek = { newPosition ->
                screenState.onInteraction()
                val manager = EnhancedPlayerManager.getInstance()
                if (playerState.isLive) {
                    manager.seekToLiveTimeline(newPosition)
                } else {
                    manager.seekTo(newPosition)
                }
            },
            onScrubbingChange = { scrubbing ->
                screenState.isScrubbing = scrubbing
                screenState.onInteraction()
            },
        )
    val controlsPane =
        if (tabletop == null) Modifier else Modifier.align(Alignment.BottomCenter).height(tabletop.controlsHeight).clipToBounds()
    // The lock's touch shield must still cover both halves of the screen.
    PlayerControlsOverlay(
        state = controlsState,
        actions = controlsActions,
        currentPosition = { screenState.currentPosition },
        modifier =
            (if (screenState.isTouchLocked) Modifier else controlsPane)
                .fadedOutByCollapse(collapseFraction)
                .videoStageKeyboardShortcuts(session, controlsActions, controlsState.hasPrevious, controlsState.hasNext),
        bufferedPercentage = bufferedFraction,
        windowInsets = if (tabletop == null) WindowInsets(0, 0, 0, 0) else WindowInsets.navigationBars,
        isLayerPlaced = { collapseFraction() < BODY_CONTENT_MAX_EXPAND_FRACTION },
        hideAtOnce = sidePanelOpening,
    )

    AutoplayCountdownOverlay(modifier = controlsPane)

    PlayerSaveShareSheets(saveShare) { subject ->
        playerViewModel.openInExternalPlayer(subject.videoId, subject.title, subject.isShort, subject.isLive)
    }
}
