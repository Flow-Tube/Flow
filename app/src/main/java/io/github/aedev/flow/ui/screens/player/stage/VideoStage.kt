package io.github.aedev.flow.ui.screens.player.stage

import android.content.res.Configuration
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.ui.components.shared.MediaBufferingIndicator
import io.github.aedev.flow.ui.components.shared.SpeedSwipeDrag
import io.github.aedev.flow.ui.components.shared.VideoThumbnailImage
import io.github.aedev.flow.ui.components.videoplayer.VideoPlayerSurface
import io.github.aedev.flow.ui.components.videoplayer.fadedOutByCollapse
import io.github.aedev.flow.ui.components.videoplayer.gesture.chapterSkipTarget
import io.github.aedev.flow.ui.components.videoplayer.gesture.videoPlayerControls
import io.github.aedev.flow.ui.components.videoplayer.motion.rememberPlayerGestureThresholds
import io.github.aedev.flow.ui.components.videoplayer.overlay.ChapterSkipFeedback
import io.github.aedev.flow.ui.components.videoplayer.subtitle.Media3SubtitleOverlay
import io.github.aedev.flow.ui.screens.player.saveChosenPlaybackSpeed
import io.github.aedev.flow.ui.screens.player.state.PlayerResizeMode
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.PlayerSheet
import io.github.aedev.flow.ui.screens.player.state.effectiveResizeMode
import io.github.aedev.flow.ui.screens.player.state.pictureSizeOf
import io.github.aedev.flow.ui.screens.player.state.toResizeMode
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlin.math.abs

/**
 * The player's video slot: the surface itself, the gesture and zoom transforms wrapped around it,
 * and the overlays and controls that mount on top once the sheet is at rest near expanded.
 */
@UnstableApi
@Composable
internal fun VideoStage(
    modifier: Modifier,
    session: VideoPlayerStageSession,
    isMinimized: Boolean,
    localIsInPipMode: Boolean,
    expandedSurfacesMounted: Boolean,
    expandedSurfacesPlaced: () -> Boolean,
    videoAspectRatio: Float,
    croppedByPanel: Boolean,
    canGoPrevious: Boolean,
    isCommentsAvailable: Boolean,
    canUseFullscreenSidePanel: Boolean,
    updateBrightnessLevel: (Float) -> Unit,
    rememberSubtitleLanguage: (String) -> Unit,
    onDecodedVideoAspectRatioChanged: (Float) -> Unit,
    onSbSubmitClick: () -> Unit,
    onCastClick: () -> Unit,
) {
    val video = session.video
    val screenState = session.screenState
    val playerState = session.playerState
    val playerUiState = session.uiState
    val playerSheetState = session.sheetState
    val prefs = session.prefs
    val scope = session.scope
    val activity = session.activity
    val audioSystemInfo = session.audioSystemInfo
    val stageConfiguration = LocalConfiguration.current
    val isLandscapeWindow = stageConfiguration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val tabletop = session.tabletop
    val playerPreferences = remember(session.context) { PlayerPreferences(session.context) }
    val spherical = playerState.showsSpherical
    val resizeMode =
        effectiveResizeMode(
            isFullscreen = session.isFullscreenShown && !localIsInPipMode,
            spherical = spherical,
            override = screenState.resizeModeOverride,
            startMode = prefs.fullscreenStartSize.toResizeMode(),
            videoAspectRatio = videoAspectRatio,
            portraitLayout =
                tabletop?.portraitVideo ?: usesPortraitFullscreenLayout(
                    isFullscreen = session.isFullscreenShown,
                    isFullscreenPortrait = screenState.isFullscreenPortrait,
                    videoAspectRatio = videoAspectRatio,
                    orientationRequestIgnored = session.context.orientationRequestIgnored(stageConfiguration),
                    windowIsPortrait = stageConfiguration.screenHeightDp > stageConfiguration.screenWidthDp,
                ),
            croppedByPanel = croppedByPanel && !localIsInPipMode,
        )
    SideEffect { screenState.resizeModeOnScreen = resizeMode }
    // The button, a pinch and the player menu all pick a size through the override.
    LaunchedEffect(screenState, playerPreferences) {
        snapshotFlow { screenState.resizeModeOverride }
            .filterNotNull()
            .collect { mode -> playerPreferences.setFullscreenLastPictureSize(pictureSizeOf(mode)) }
    }
    // Only a fitted picture has bars to fill; a zoomed or stretched one already fills the box.
    val fillAspectRatio by rememberUpdatedState(
        if (spherical || !(screenState.isFullscreen || isLandscapeWindow) || resizeMode != PlayerResizeMode.FIT) 0f else videoAspectRatio,
    )
    // The page player has no resize mode of its own to switch, so its pinch only ever zooms.
    val pinchResizes by rememberUpdatedState(session.isFullscreenShown && !spherical)
    val pinchZoom by rememberUpdatedState(prefs.pinchZoomMode)
    val gesturesActive = !isMinimized && !localIsInPipMode && !screenState.isTouchLocked
    val haptics = LocalHapticFeedback.current
    val chapters = playerUiState.chapters
    val chapterStartsMs = remember(chapters) { chapters.map { it.startTimeSeconds * 1000L } }
    val canSkipChapters = prefs.chapterSkipGestureEnabled && chapterStartsMs.isNotEmpty() && !playerState.isLive
    val playerManager = remember { EnhancedPlayerManager.getInstance() }
    val skipChapter by rememberUpdatedState { forward: Boolean ->
        val position = playerManager.getPlayer()?.currentPosition ?: screenState.currentPosition
        chapterSkipTarget(chapterStartsMs, position, forward)?.let { index ->
            playerManager.seekTo(chapterStartsMs[index], exact = true)
            screenState.showSeekBackAnimation = false
            screenState.showSeekForwardAnimation = false
            val title = chapters[index].title.orEmpty().ifBlank { session.context.getString(R.string.player_chapter_number, index + 1) }
            screenState.chapterSkip = ChapterSkipFeedback(title = title, forward = forward)
            screenState.showChapterSkip = true
            haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
        }
    }

    val onSpeedSwipeEnd: (Float) -> Unit = { speed ->
        screenState.normalSpeed = speed
        scope.saveChosenPlaybackSpeed(
            playerPreferences = playerPreferences,
            speed = speed,
            rememberPlaybackSpeed = prefs.rememberPlaybackSpeed,
            channelId = playerUiState.cachedVideo?.channelId,
        )
    }
    val twoFingerSpeed =
        rememberTwoFingerSpeedDrag(
            playerManager = playerManager,
            step = prefs.speedSwipeStep,
            onSpeed = { speed ->
                screenState.speedSwipeLevel = speed
                screenState.speedSwipeCentred = true
                screenState.showSpeedSwipeOverlay = true
            },
            onEnd = onSpeedSwipeEnd,
        )

    // ALWAYS use the same video surface
    val exitGive = rememberExitDragGive(screenState, session.isFullscreenShown)
    val tapAndDrag =
        if (gesturesActive) {
            modifier
                .videoPlayerControls(
                    isSpeedBoostActive = screenState.isSpeedBoostActive,
                    onSpeedBoostChange = { screenState.isSpeedBoostActive = it },
                    showControls = session.controlsVisible,
                    onShowControlsChange = { screenState.showControls = it },
                    onShowSeekBackChange = { shown ->
                        screenState.showSeekBackAnimation = shown
                        if (shown) screenState.showChapterSkip = false
                    },
                    onShowSeekForwardChange = { shown ->
                        screenState.showSeekForwardAnimation = shown
                        if (shown) screenState.showChapterSkip = false
                    },
                    onSeekAccumulate = { screenState.seekAccumulation = kotlin.math.abs(it) },
                    currentPosition = { screenState.currentPosition },
                    duration = screenState.duration,
                    scope = scope,
                    // The gestures follow what is on screen: during the wait for the window to turn,
                    // the layout is still the one being left, and so are its gestures.
                    isFullscreen = session.isFullscreenShown,
                    onBrightnessChange = updateBrightnessLevel,
                    onShowBrightnessChange = { screenState.showBrightnessOverlay = it },
                    onVolumeChange = { level ->
                        screenState.volumeLevel = level
                        playerManager.setVolumeBoost(if (level > 1f) level else 1f)
                    },
                    onShowVolumeChange = { screenState.showVolumeOverlay = it },
                    onSeekDragChange = { dragging ->
                        screenState.isSeekDragging = dragging
                        screenState.onInteraction()
                    },
                    onSeekCancelArmed = { screenState.isSeekCancelArmed = it },
                    onSeekDragUpdate = { targetMs, deltaMs ->
                        screenState.seekDragTargetMs = targetMs
                        screenState.seekDragDeltaMs = deltaMs
                    },
                    brightnessLevel = { screenState.brightnessLevel },
                    volumeLevel = { screenState.volumeLevel },
                    maxVolume = audioSystemInfo.maxVolume,
                    audioManager = audioSystemInfo.audioManager,
                    activity = activity,
                    brightnessSwipeGesturesEnabled = prefs.brightnessSwipeGesturesEnabled,
                    volumeSwipeGesturesEnabled = prefs.volumeSwipeGesturesEnabled,
                    seekSwipeGesturesEnabled = prefs.seekSwipeGesturesEnabled,
                    allowVolumeBoost = prefs.allowVolumeBoost,
                    speedSwipeSide = prefs.speedSwipeSide,
                    speedSwipeStep = prefs.speedSwipeStep,
                    onSpeedSwipe = { speed ->
                        screenState.speedSwipeLevel = speed
                        screenState.speedSwipeCentred = false
                        screenState.showSpeedSwipeOverlay = true
                    },
                    onSpeedSwipeEnd = onSpeedSwipeEnd,
                    doubleTapSeekMs = prefs.doubleTapSeekSeconds * 1000L,
                    seekZoneFraction = prefs.doubleTapSeekZone.sideFraction,
                    seekZoneReachesEdges = prefs.doubleTapSeekZone.reachesEdges,
                    controlsShowDelay = prefs.controlsShowDelay,
                    longPressPlaybackSpeed = prefs.longPressPlaybackSpeed,
                    holdSpeedSlide = prefs.holdSpeedSlide,
                    onBoostSpeedChange = { screenState.boostSpeed = it },
                    onExitFullscreen = { releaseOffsetPx, releaseVelocityPx ->
                        if (!isLandscapeWindow && tabletop == null) {
                            playerSheetState.exitPortraitFullscreenFrom(releaseOffsetPx, releaseVelocityPx)
                        }
                        screenState.isFullscreen = false
                        screenState.isFullscreenPortrait = false
                    },
                    onExitFullscreenDrag = { offsetPx -> screenState.exitDragOffsetY = offsetPx },
                    onMoreVideos =
                        if (canUseFullscreenSidePanel && prefs.moreVideosSwipeEnabled) {
                            {
                                screenState.showControls = false
                                screenState.open(PlayerSheet.MoreVideos)
                            }
                        } else {
                            null
                        },
                    onMoreVideosDrag = { offsetPx -> screenState.moreVideosDragY = offsetPx },
                    isSeekForwardActive = screenState.showSeekForwardAnimation,
                    isSeekBackActive = screenState.showSeekBackAnimation,
                    onTapWindowChange = { screenState.isTapWindowOpen = it },
                    // A drag on a 360 video looks around instead.
                    dragGesturesEnabled = !spherical,
                )
        } else {
            modifier
        }
    // Pinch coordinates and the fill detent belong to the picture, not the controls below the fold.
    val pictureGestures =
        if (gesturesActive) {
            Modifier
                .videoStageZoom(
                    scope = scope,
                    screenState = screenState,
                    haptics = haptics,
                    spherical = spherical,
                    fillAspectRatio = { fillAspectRatio },
                    pinchResizes = { pinchResizes },
                    pinchZoom = { pinchZoom },
                    onTwoFingerDoubleTap = if (canSkipChapters) { forward -> skipChapter(forward) } else null,
                    twoFingerSpeed = twoFingerSpeed.takeIf { prefs.twoFingerSpeedSwipe && session.isFullscreenShown && !spherical },
                ).graphicsLayer {
                    if (session.isFullscreenShown) translationY = screenState.exitDragOffsetY
                    scaleX = 1f - exitGive.value
                    scaleY = 1f - exitGive.value
                }
        } else {
            Modifier
        }

    // Removed rather than just unplaced while the player is small, so the panel's reads stop with it.
    val expandedSurfacesPlacedNow by remember { derivedStateOf(expandedSurfacesPlaced) }
    val firstFrameVideoId by playerManager.firstFrameVideoId.collectAsStateWithLifecycle()

    val picture =
        if (tabletop == null) Modifier.fillMaxSize() else Modifier.fillMaxWidth().height(tabletop.videoHeight)
    Box(modifier = if (tabletop == null) tapAndDrag.then(pictureGestures) else tapAndDrag) {
        // Zoomable layer: video + subtitles scale together with the pinch transform
        Box(
            modifier =
                picture
                    .clipToBounds()
                    .then(if (tabletop == null) Modifier else pictureGestures)
                    .graphicsLayer {
                        if (!isMinimized) {
                            // A picture pinched smaller than the view would sit shrunken in the PiP window.
                            val zoom = if (localIsInPipMode) maxOf(1f, screenState.zoomScale) else screenState.zoomScale
                            scaleX = zoom
                            scaleY = zoom
                            translationX = screenState.zoomOffsetX
                            translationY = screenState.zoomOffsetY
                        }
                    },
        ) {
            VideoPlayerSurface(
                video = video,
                resizeMode = resizeMode,
                modifier = Modifier.fillMaxSize(),
                onVideoAspectRatioChanged = onDecodedVideoAspectRatioChanged,
                cornerRadiusPx = { if (localIsInPipMode) 0f else playerSheetState.morphCornerRadiusPx() },
                ambientMode = prefs.ambientModeEnabled && !isMinimized && !localIsInPipMode,
                ambientAlpha = { ambientCollapseAlpha(playerSheetState.fraction) },
                ambientFrames = session.ambient.frames,
                ambientGlow = session.ambient.glow,
                ambientStoryboard = playerUiState.storyboard,
                spherical = spherical,
                sphericalMotion = prefs.sphericalMotionEnabled,
                sphericalTouch = gesturesActive,
                sphericalStill = !playerState.playWhenReady || playerState.hasEnded,
                sphericalZoom = { screenState.zoomScale },
                sphericalDragSpeed = prefs.sphericalDragSpeed,
                frameSource = screenState.videoFrames,
            )
            if (expandedSurfacesMounted && !localIsInPipMode) {
                Media3SubtitleOverlay(
                    enabled = playerState.selectedSubtitleUrl != null,
                    isAutoGenerated =
                        playerState.availableSubtitles
                            .firstOrNull { it.url == playerState.selectedSubtitleUrl }
                            ?.isAutoGenerated == true,
                    style = screenState.subtitleStyle,
                    bottomPadding =
                        screenState.subtitleStyle.bottomPaddingFor(
                            isFullscreen = screenState.isFullscreen,
                            isVertical = tabletop?.portraitVideo ?: (stageConfiguration.screenHeightDp > stageConfiguration.screenWidthDp),
                        ),
                    videoAspectRatio = videoAspectRatio,
                    resizeMode = resizeMode,
                    modifier = Modifier.fillMaxSize().fadedOutByCollapse { playerSheetState.fraction },
                )
            }
            // Until this video's first frame, the box shows its thumbnail: the card it grew out of,
            // rather than black or the previous video's last frame. Sound only keeps it up for good.
            if (firstFrameVideoId != video.id || playerUiState.isBackgroundPlaybackMode) {
                VideoThumbnailImage(
                    videoId = video.id,
                    model = video.thumbnailUrl,
                    contentDescription = null,
                    modifier =
                        Modifier.fillMaxSize().graphicsLayer {
                            shape = RoundedCornerShape(playerSheetState.morphCornerRadiusPx())
                            clip = true
                        },
                    contentScale = ContentScale.Crop,
                    placeholderKey = playerSheetState.posterPlaceholderKey,
                )
            }
        } // end zoomable layer

        if (expandedSurfacesMounted && !localIsInPipMode) {
            Box(modifier = picture.fadedOutByCollapse { playerSheetState.fraction }) {
                if (playerUiState.isBackgroundPlaybackMode) SoundOnlyLabel(modifier = Modifier.align(Alignment.Center))
                VideoStageOverlays(session = session)
            }
        }

        // Controls overlay - fully expanded only
        var showRemainingTime by rememberSaveable { mutableStateOf(false) }
        if (!playerUiState.isUpcoming && expandedSurfacesMounted && !localIsInPipMode) {
            VideoStageControls(
                session = session,
                collapseFraction = { playerSheetState.fraction },
                videoAspectRatio = videoAspectRatio,
                resizeMode = resizeMode,
                canGoPrevious = canGoPrevious,
                isCommentsAvailable = isCommentsAvailable,
                canUseFullscreenSidePanel = canUseFullscreenSidePanel,
                showRemainingTime = showRemainingTime,
                onToggleRemainingTime = { showRemainingTime = !showRemainingTime },
                rememberSubtitleLanguage = rememberSubtitleLanguage,
                onSbSubmitClick = onSbSubmitClick,
                onCastClick = onCastClick,
            )
        }

        // The controls carry their own spinner in the play slot; the touch lock hides it with them.
        if (expandedSurfacesMounted && !isMinimized && !localIsInPipMode) {
            Box(modifier = picture) {
                MediaBufferingIndicator(
                    visible = playerState.isBuffering && (!session.controlsVisible || screenState.isTouchLocked),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        if (expandedSurfacesPlacedNow && expandedSurfacesMounted && !localIsInPipMode) {
            Box(modifier = picture.fadedOutByCollapse { playerSheetState.fraction }) {
                PlayerStatsLayer(session = session)
            }
        }
    }
}

/** The ambient glow fades out before the bars are removed halfway down a collapse (#2254). */
private fun ambientCollapseAlpha(fraction: Float): Float = (1f - (fraction - 0.3f) / 0.2f).coerceIn(0f, 1f)

/** How much smaller the video gets as an exit drag reaches its commit point. */
private const val EXIT_DRAG_SHRINK = 0.05f

/**
 * How much the video gives as it is pulled out of fullscreen: it follows the drag toward 95% over
 * the travel that commits the exit, and eases back once fullscreen ends, so a portrait exit, where
 * the slide takes over from the finger, does not jump back to full size as it starts.
 */
@Composable
private fun rememberExitDragGive(
    screenState: PlayerScreenState,
    isFullscreenShown: Boolean,
): Animatable<Float, AnimationVector1D> {
    val give = remember { Animatable(0f) }
    val commitPx = rememberPlayerGestureThresholds().exitFullscreenDrag
    val settle = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val shown by rememberUpdatedState(isFullscreenShown)
    LaunchedEffect(screenState, commitPx) {
        snapshotFlow { if (shown) screenState.exitDragOffsetY else 0f }
            .collectLatest { offset ->
                if (offset != 0f) {
                    give.snapTo((abs(offset) / commitPx).coerceIn(0f, 1f) * EXIT_DRAG_SHRINK)
                } else {
                    give.animateTo(0f, settle)
                }
            }
    }
    return give
}

/**
 * The speed swipe two fingers drive in fullscreen, kept across recompositions so the gesture handler
 * holding it is not restarted, and reading the latest [step] and callbacks when it runs.
 */
@Composable
private fun rememberTwoFingerSpeedDrag(
    playerManager: EnhancedPlayerManager,
    step: Float,
    onSpeed: (Float) -> Unit,
    onEnd: (Float) -> Unit,
): SpeedSwipeDrag {
    val haptics = LocalHapticFeedback.current
    val currentStep by rememberUpdatedState(step)
    val currentOnSpeed by rememberUpdatedState(onSpeed)
    val currentOnEnd by rememberUpdatedState(onEnd)
    return remember(haptics, playerManager) {
        SpeedSwipeDrag(
            haptics = haptics,
            step = { currentStep },
            currentSpeed = { playerManager.getPlayer()?.playbackParameters?.speed ?: playerManager.playerState.value.playbackSpeed },
            isLiveStream = { playerManager.playerState.value.isLive || playerManager.getPlayer()?.isCurrentMediaItemLive == true },
            setSpeed = { playerManager.setPlaybackSpeed(it) },
            onSpeed = { currentOnSpeed(it) },
            onEnd = { currentOnEnd(it) },
        )
    }
}
