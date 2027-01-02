package io.github.aedev.flow.ui.screens.player

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.player.dlna.DlnaCastManager
import io.github.aedev.flow.player.pipStopOf
import io.github.aedev.flow.ui.components.layout.flowWindowAdaptiveInfo
import io.github.aedev.flow.ui.components.videoplayer.DraggablePlayerLayout
import io.github.aedev.flow.ui.components.videoplayer.MiniPlayerDock
import io.github.aedev.flow.ui.components.videoplayer.PlayerDraggableState
import io.github.aedev.flow.ui.components.videoplayer.PlayerSheetValue
import io.github.aedev.flow.ui.screens.player.effects.*
import io.github.aedev.flow.ui.screens.player.stage.*
import io.github.aedev.flow.ui.screens.player.state.*
import io.github.aedev.flow.ui.screens.player.state.supportingPaneReserve
import io.github.aedev.flow.ui.utils.LocalWindowIsLandscape
import io.github.aedev.flow.ui.utils.LocalWindowSizeClass
import io.github.aedev.flow.ui.utils.flowWindowDpSize
import io.github.aedev.flow.ui.utils.rememberIsInPipMode
import io.github.aedev.flow.ui.utils.rememberIsInSplitOrFreeformWindow
import io.github.aedev.flow.ui.utils.rememberIsPhoneScreen
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.launch

/**
 * VideoPlayerHost - The main video player overlay that sits above everything.
 *
 * This composable handles:
 * - Draggable player layout (expanded/collapsed states)
 * - All player effects (position tracking, controls, PiP, etc.)
 * - Dialogs and bottom sheets
 * - PiP mode rendering
 *
 * @param video The current video to play (null if no video)
 * @param isVisible Whether the player overlay should be visible
 * @param playerSheetState State of the draggable player (expanded/collapsed)
 * @param onClose Called when the player is closed
 * @param onNavigateToChannel Called when navigating to a channel
 * @param onNavigateToShorts Called when navigating to shorts
 * @param onNavigateToPlaylist Called with a playlist or Mix id tapped in the related lane
 */
@UnstableApi
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun VideoPlayerHost(
    video: Video?,
    isVisible: Boolean,
    playerSheetState: PlayerDraggableState,
    bottomPadding: androidx.compose.ui.unit.Dp = 0.dp,
    startInset: androidx.compose.ui.unit.Dp = 0.dp,
    miniDock: MiniPlayerDock? = null,
    miniPlayerScale: Float = 0.45f,
    miniPlayerShowSkipControls: Boolean = false,
    miniPlayerShowNextPrevControls: Boolean = false,
    commentsPlace: CommentsPlace = remember { CommentsPlace() },
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    onNavigateToChannel: (String) -> Unit,
    onNavigateToShorts: (String) -> Unit,
    onNavigateToPlaylist: (String) -> Unit,
    onOpenQueue: (() -> Unit)? = null,
) {
    if (video == null || !isVisible) return

    val context = LocalContext.current
    val activity = context as ComponentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val playerViewModel: VideoPlayerViewModel = hiltViewModel(activity)
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val playerState by EnhancedPlayerManager.getInstance().playerState.collectAsStateWithLifecycle()
    val sponsorSegments by EnhancedPlayerManager.getInstance().sponsorSegments.collectAsStateWithLifecycle()

    val screenState = rememberPlayerScreenState(commentsPlace)
    LaunchedEffect(playerSheetState.currentValue) {
        screenState.isPlayerExpanded = playerSheetState.currentValue == PlayerSheetValue.Expanded
    }
    val audioSystemInfo = rememberAudioSystemInfo(context)
    val pipPreferences = rememberPipPreferences(context)
    val canGoPrevious by playerViewModel.canGoPrevious.collectAsStateWithLifecycle()
    val commentsUiState = rememberPlayerCommentsUiState(playerViewModel)

    val prefs = rememberVideoPlayerPreferences(context)
    val rememberSubtitleLanguage: (String) -> Unit = { language ->
        scope.launch { prefs.preferences.setPreferredSubtitleLanguage(language) }
    }
    val isCommentsAvailable = prefs.commentsEnabled && !playerUiState.isLive

    PlayerVolumeEffects(
        videoId = video.id,
        screenState = screenState,
        audioSystemInfo = audioSystemInfo,
        allowVolumeBoost = prefs.allowVolumeBoost,
        volumeSwipeGesturesEnabled = prefs.volumeSwipeGesturesEnabled,
    )

    var decodedVideoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    val videoAspectRatio =
        playerState.sourceVideoAspectRatio
            .takeIf { playerState.currentVideoId == video.id }
            ?: decodedVideoAspectRatio
    val localIsInPipMode by GlobalPlayerState.isInPipMode.collectAsStateWithLifecycle()
    val isEnteringPip by GlobalPlayerState.isEnteringPip.collectAsStateWithLifecycle()
    val config = LocalConfiguration.current
    val isLandscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val windowSizeClass = LocalWindowSizeClass.current
    val isLandscapeWindow = LocalWindowIsLandscape.current
    val isPhone = rememberIsPhoneScreen()
    val windowLayoutMode = playerWindowLayoutModeFor(windowSizeClass, isLandscapeWindow, isPhone)
    val isLargeWindow = windowLayoutMode != PlayerLayoutMode.COMPACT
    val isTwoPaneWindow = windowLayoutMode == PlayerLayoutMode.WIDE
    val windowShared = rememberIsInSplitOrFreeformWindow()
    val isInPipWindow = rememberIsInPipMode()
    val pipForcedFullscreen = remember { mutableStateOf(false) }
    val adaptiveInfo = flowWindowAdaptiveInfo()
    val tabletopLayout =
        when {
            windowShared || playerUiState.isUpcoming -> null
            isInPipWindow || localIsInPipMode || isEnteringPip || pipForcedFullscreen.value -> null
            else -> tabletopPlayerLayout(adaptiveInfo.windowPosture, flowWindowDpSize(), LocalDensity.current)
        }
    val tabletop = tabletopLayout?.takeIf { screenState.isFullscreen && playerSheetState.currentValue == PlayerSheetValue.Expanded }
    val paneScaffoldDirective = calculatePaneScaffoldDirective(adaptiveInfo)
    val detailPaneWidth = if (isTwoPaneWindow) paneScaffoldDirective.supportingPaneReserve() else 0.dp
    val playerLayoutMode =
        playerLayoutModeFor(
            windowSizeClass = windowSizeClass,
            isLandscapeWindow = isLandscapeWindow,
            isPhone = isPhone,
            isFullscreen = screenState.isFullscreen,
            isInPipMode = localIsInPipMode,
        )
    val mediaSheetGeometry =
        rememberPlayerMediaSheetGeometry(
            screenState = screenState,
            adaptivePlayerSizeEnabled = prefs.adaptivePlayerSizeEnabled,
            videoAspectRatio = videoAspectRatio,
            sheetsHostedBesideVideo = playerLayoutMode == PlayerLayoutMode.WIDE,
            coversPlayer = playerSheetState.isScrolledAway,
        )
    val effectiveVideoAspectRatio = mediaSheetGeometry.effectiveVideoAspectRatio
    val videoBand = belowVideoBand(prefs.idleProgressBar, isTwoPaneWindow)
    var expandedPlayerBottomPx by remember { mutableStateOf<() -> Float>({ 0f }) }

    PlayerScreenStateEffects(
        videoId = video.id,
        spherical = playerState.showsSpherical,
        screenState = screenState,
        prefs = prefs,
        onResetVideoAspectRatio = { decodedVideoAspectRatio = 16f / 9f },
    )

    val progressProvider = remember(screenState) { { screenState.playbackFraction() } }

    val updateBrightnessLevel =
        brightnessLevelUpdater(
            screenState = screenState,
            playerPreferences = prefs.preferences,
            rememberBrightnessEnabled = prefs.rememberBrightnessEnabled,
            scope = scope,
        )

    AutomaticFullscreenEffect(
        isLandscape = isLandscape,
        isLargeWindow = isLargeWindow,
        isTabletop = tabletopLayout != null,
        isInPipMode = localIsInPipMode,
        windowShared = windowShared,
        playerSheetState = playerSheetState,
        screenState = screenState,
    )

    LiveChatVisibilityEffect(
        playerSheetState = playerSheetState,
        screenState = screenState,
        layoutMode = playerLayoutMode,
        viewModel = playerViewModel,
    )

    AutoplayCommentsHoldEffect(screenState = screenState, viewModel = playerViewModel)

    PlayerSheetSessionEffects(
        playerSheetState = playerSheetState,
        uiState = playerUiState,
        viewModel = playerViewModel,
        isInPipMode = localIsInPipMode,
        onMinimize = onMinimize,
    )

    val fullscreenOpen by playerViewModel.fullscreenOpen.collectAsStateWithLifecycle()
    OpenInFullscreenEffect(
        videoId = video.id,
        requestedVideoId = fullscreenOpen,
        playerSheetState = playerSheetState,
        screenState = screenState,
        isInPipMode = localIsInPipMode,
        isVideoShapeKnown = {
            playerState.currentVideoId == video.id && (playerState.sourceVideoAspectRatio != null || playerState.isPrepared)
        },
        onConsumed = playerViewModel::consumeFullscreenOpen,
    )

    PlayerBackEffects(
        playerSheetState = playerSheetState,
        screenState = screenState,
        isInPipMode = localIsInPipMode,
        isTabletop = tabletop != null,
    )

    val isMinimized by remember(playerSheetState) {
        derivedStateOf { playerSheetState.fraction > 0.5f }
    }

    val expandedSurfacesMounted by rememberExpandedSurfacesMounted(
        playerSheetState = playerSheetState,
        isMinimized = isMinimized,
    )
    val expandedSurfacesPlaced = remember(playerSheetState) { { playerSheetState.fraction <= 0.5f } }

    SeekDragResetEffect(
        screenState = screenState,
        isMinimized = isMinimized,
        isInPipMode = localIsInPipMode,
    )

    PositionTrackingEffect(
        isPlaying = playerState.playWhenReady,
        screenState = screenState,
        showsPreciseProgress =
            !isMinimized && !localIsInPipMode &&
                (tabletop != null || screenState.showControls || !screenState.isFullscreen),
    )

    PlaybackRefocusEffect(
        screenState = screenState,
        lifecycleOwner = lifecycleOwner,
    )

    AutoHideControlsEffect(
        showControls = screenState.showControls,
        isPlaying = playerState.playWhenReady,
        hasEnded = playerState.hasEnded,
        lastInteractionTimestamp = screenState.lastInteractionTimestamp,
        isTouchLocked = screenState.isTouchLocked,
        isScrubbing = screenState.isScrubbing || screenState.isSeekDragging,
        onHideControls = { screenState.showControls = false },
    )

    GestureOverlayAutoHideEffect(screenState, seekStepSeconds = prefs.doubleTapSeekSeconds)

    SetupPipEffects(
        context = context,
        activity = activity,
        isPlaying = playerState.playWhenReady,
        isBackgroundPlaybackMode = playerUiState.isBackgroundPlaybackMode,
        videoAspectRatio = videoAspectRatio,
        pipPreferences = pipPreferences,
        hasNext = playerState.hasNext || playerUiState.relatedVideos.isNotEmpty(),
        stop = pipStopOf(ended = playerState.hasEnded, failed = playerUiState.error != null && !playerUiState.isUpcoming),
        playerViewModel = playerViewModel,
    )

    val fullscreenShown =
        rememberShownFullscreen(
            isFullscreen = screenState.isFullscreen || isInPipWindow,
            isFullscreenPortrait = screenState.isFullscreenPortrait,
            videoAspectRatio = effectiveVideoAspectRatio,
            windowIsLandscape = isLandscape,
            rotationHonoured =
                tabletopLayout == null && !isInPipWindow && !windowShared && !isLargeWindow && !context.orientationRequestIgnored(config),
        )
    VideoPlayerSessionEffects(
        video = video,
        activity = activity,
        lifecycleOwner = lifecycleOwner,
        playerSheetState = playerSheetState,
        screenState = screenState,
        playerState = playerState,
        playerUiState = playerUiState,
        playerViewModel = playerViewModel,
        prefs = prefs,
        isLandscape = isLandscape,
        isLargeWindow = isLargeWindow,
        windowShared = windowShared,
        isTabletop = tabletopLayout != null,
        fullscreenShown = fullscreenShown,
        effectiveVideoAspectRatio = effectiveVideoAspectRatio,
        localIsInPipMode = localIsInPipMode,
        isEnteringPip = isEnteringPip,
        pipForcedFullscreen = pipForcedFullscreen,
        expandedSurfacesMounted = expandedSurfacesMounted,
        rememberSubtitleLanguage = rememberSubtitleLanguage,
    )

    val floatingSponsorSkipBottomPadding =
        when {
            tabletop != null -> 16.dp
            fullscreenShown -> maxOf(WindowInsets.systemBars.asPaddingValues().calculateBottomPadding() + 128.dp, 136.dp)
            else -> 56.dp
        }

    val stageSession =
        VideoPlayerStageSession(
            video = video,
            context = context,
            activity = activity,
            scope = scope,
            screenState = screenState,
            playerState = playerState,
            uiState = playerUiState,
            commentsUiState = commentsUiState,
            viewModel = playerViewModel,
            sheetState = playerSheetState,
            prefs = prefs,
            audioSystemInfo = audioSystemInfo,
            pipPreferences = pipPreferences,
            isFullscreenShown = fullscreenShown,
            tabletop = tabletop,
            ambient = rememberPlayerAmbient(prefs, fullscreenShown, expandedSurfacesMounted, localIsInPipMode, playerLayoutMode),
        )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val mediaSheetHeights =
            rememberMediaSheetHeights(
                geometry = mediaSheetGeometry,
                isFullscreen = screenState.isFullscreen,
                fullScreenHeightPx = constraints.maxHeight.toFloat(),
                playerWidthPx = constraints.maxWidth.toFloat(),
                expandedPlayerBottomPx = expandedPlayerBottomPx,
                sheetShown = screenState.activeSheet != PlayerSheet.None,
                belowVideoBand = videoBand,
                fallbackScreenHeight = config.screenHeightDp.dp,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
            )
        val canUseFullscreenSidePanel = screenState.isFullscreen && tabletop == null && maxWidth > maxHeight
        val sidePanelState =
            rememberFullscreenSidePanelState(
                screenState = screenState,
                playerUiState = playerUiState,
                commentsEnabled = prefs.commentsEnabled,
                canUseFullscreenSidePanel = canUseFullscreenSidePanel,
                maxWidth = maxWidth,
                maxHeight = maxHeight,
                widthPreset = prefs.fullscreenSidePanelWidth,
                scope = scope,
            )

        FullscreenSidePanelGround(sidePanelState)
        DraggablePlayerLayout(
            state = playerSheetState,
            progress = progressProvider,
            isFullscreen = fullscreenShown,
            isTabletop = tabletop != null,
            thumbnailUrl =
                if (tabletop == null && prefs.ambientModeEnabled && screenState.isFullscreenFitted && !playerState.showsSpherical) {
                    video.thumbnailUrl.takeIf { it.isNotEmpty() }
                        ?: ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(video.id)
                } else {
                    null
                },
            videoAspectRatio = effectiveVideoAspectRatio,
            expandedPlayerHeightFractionOverride = mediaSheetGeometry.playerHeightFractionOverride,
            belowVideoBand = videoBand,
            scrollAwayEnabled = prefs.playerScrollAwayEnabled,
            contentKey = video.id,
            bottomPadding = bottomPadding,
            miniPlayerScale = miniPlayerScale,
            isLargeWindow = isLargeWindow,
            isTwoPaneWindow = isTwoPaneWindow,
            detailPaneWidth = detailPaneWidth,
            startInset = startInset,
            miniDock = miniDock,
            tapToExpand = true,
            statusBarGlow = { PlayerAmbientStatusBar(stageSession, it) },
            onDismiss = onClose,
            onCollapseGesture = {
                screenState.isFullscreen = false
                screenState.isFullscreenPortrait = false
                screenState.dismissMediaSheets()
                GlobalPlayerState.showMiniPlayer()
            },
            onFullscreenGesture = {
                screenState.dismissMediaSheets()
                screenState.isFullscreenPortrait = false
                screenState.isFullscreen = true
            },
            onEnterPortraitFullscreen = {
                screenState.dismissMediaSheets()
                screenState.isFullscreenPortrait = true
                screenState.isFullscreen = true
            },
            onExpandedPlayerBottomChanged = { bottom -> expandedPlayerBottomPx = bottom },
            modifier =
                Modifier
                    .align(Alignment.CenterStart)
                    .width(sidePanelState.playerWidth)
                    .fillMaxHeight()
                    .then(sidePanelState.playerSlide(videoAspectRatio)),
            videoContent = { modifier ->
                VideoStage(
                    modifier = modifier,
                    session = stageSession,
                    isMinimized = isMinimized,
                    localIsInPipMode = localIsInPipMode,
                    expandedSurfacesMounted = expandedSurfacesMounted,
                    expandedSurfacesPlaced = expandedSurfacesPlaced,
                    videoAspectRatio = videoAspectRatio,
                    croppedByPanel = mediaSheetGeometry.cropsVideo,
                    canGoPrevious = canGoPrevious,
                    isCommentsAvailable = isCommentsAvailable,
                    canUseFullscreenSidePanel = canUseFullscreenSidePanel,
                    updateBrightnessLevel = updateBrightnessLevel,
                    rememberSubtitleLanguage = rememberSubtitleLanguage,
                    onDecodedVideoAspectRatioChanged = { decodedVideoAspectRatio = it },
                    onSbSubmitClick = {
                        screenState.showControls = false
                        screenState.open(PlayerSheet.SbSubmit)
                    },
                    onCastClick = {
                        DlnaCastManager.startDiscovery(context)
                        screenState.open(PlayerSheet.Dlna)
                    },
                )
            },
            bodyContent = { alpha, videoHeightPx, offscreenBottomPx ->
                PlayerBodySlot(
                    session = stageSession,
                    alpha = alpha,
                    videoHeightPx = videoHeightPx,
                    offscreenBottomPx = offscreenBottomPx,
                    isLandscape = isLandscape,
                    localIsInPipMode = localIsInPipMode,
                    onClose = onClose,
                    onNavigateToChannel = onNavigateToChannel,
                    onNavigateToShorts = onNavigateToShorts,
                    onNavigateToPlaylist = onNavigateToPlaylist,
                )
            },
            miniControls = { _ ->
                MiniPlayerSlot(
                    session = stageSession,
                    miniPlayerShowSkipControls = miniPlayerShowSkipControls,
                    miniPlayerShowNextPrevControls = miniPlayerShowNextPrevControls,
                    onClose = onClose,
                    onOpenQueue = onOpenQueue,
                )
            },
        )

        val sponsorSkipShown = expandedSurfacesMounted && !localIsInPipMode && !playerSheetState.isScrolledAway
        if (!playerUiState.isUpcoming && sponsorSkipShown && sponsorSegments.isNotEmpty()) {
            SponsorSkipLayer(
                session = stageSession,
                sponsorSegments = sponsorSegments,
                expandedPlayerBottomPx = expandedPlayerBottomPx,
                playerWidth = sidePanelState.playerWidth,
                fullscreenShown = fullscreenShown,
                videoBox = playerSheetState,
                style = prefs.sbSkipButtonStyle,
                bottomPadding = floatingSponsorSkipBottomPadding,
            )
        }

        FullscreenPanels(
            session = stageSession,
            sidePanelState = sidePanelState,
            canUseFullscreenSidePanel = canUseFullscreenSidePanel,
            commentsUiState = commentsUiState,
            videoAspectRatio = videoAspectRatio,
            rememberSubtitleLanguage = rememberSubtitleLanguage,
            onNavigateToChannel = onNavigateToChannel,
        )

        VideoPlayerDialogs(
            session = stageSession,
            completeVideo = video,
            mediaSheetHeights = tabletop?.let { mediaSheetHeights.copy(expanded = it.controlsHeight) } ?: mediaSheetHeights,
            onMediaSheetProgressChange = mediaSheetGeometry.onProgressChange,
            canUseFullscreenSidePanel = canUseFullscreenSidePanel,
            playerLayoutMode = playerLayoutMode,
            commentsUiState = commentsUiState,
            onNavigateToChannel = onNavigateToChannel,
            onNavigateToShorts = onNavigateToShorts,
            onClose = onClose,
        )
    }
}
