package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.LyricsBackdrop
import io.github.aedev.flow.data.local.LyricsColour
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.data.local.MusicCoverTap
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.player.SleepTimerManager
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import io.github.aedev.flow.ui.components.musicplayer.common.InPlaceLyricsSettings
import io.github.aedev.flow.ui.components.musicplayer.common.MusicTransport
import io.github.aedev.flow.ui.components.musicplayer.common.PlayerBackdropColors
import io.github.aedev.flow.ui.components.musicplayer.common.lyricsAccentColor
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsBackdrop
import io.github.aedev.flow.ui.components.musicplayer.motion.MusicSideSwipeHud
import io.github.aedev.flow.ui.components.musicplayer.motion.musicSideSwipes
import io.github.aedev.flow.ui.components.musicplayer.motion.rememberMusicSideSwipes
import io.github.aedev.flow.ui.components.musicplayer.queue.queuePullUpGesture
import io.github.aedev.flow.ui.components.musicplayer.queue.rememberQueuePullUpState
import io.github.aedev.flow.ui.components.musicplayer.sheet.PlayerPanel
import io.github.aedev.flow.ui.components.musicplayer.sheet.PlayerPanelRequestEffect
import io.github.aedev.flow.ui.components.shared.MediaPalette
import io.github.aedev.flow.ui.components.shared.SkipDirection
import io.github.aedev.flow.ui.screens.music.AnimatedArtworkViewModel
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import io.github.aedev.flow.ui.screens.music.MusicVideoSwitchViewModel
import io.github.aedev.flow.ui.screens.music.sharedMusicPlayerViewModel
import io.github.aedev.flow.ui.utils.LocalWindowIsLandscape
import io.github.aedev.flow.ui.utils.LocalWindowSizeClass

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FullMusicPlayerContent(
    track: MusicTrack,
    isPlayerSheetExpanded: Boolean,
    sheetDragged: Boolean = false,
    palette: MediaPalette,
    backdrop: PlayerBackdropColors,
    backgroundStyle: MusicPlayerBackgroundStyle,
    hideArtwork: Boolean,
    rowButtons: List<PlayerRowButton>,
    transport: MusicTransport = MusicTransport(),
    buttonStyle: MusicButtonStyle = MusicButtonStyle.MODERN,
    inPlaceLyrics: InPlaceLyricsSettings = InPlaceLyricsSettings(),
    lyricsBackdrop: LyricsBackdrop = LyricsBackdrop.HIDE_ART,
    lyricsColour: LyricsColour = LyricsColour.ARTWORK,
    immersiveArt: ImmersiveArt = ImmersiveArt(),
    lyricLine: Boolean = false,
    hideTitle: Boolean = false,
    accentTitle: Boolean = false,
    coverTap: MusicCoverTap = MusicCoverTap.NOTHING,
    // The transport, seek bar, like and download and the action row draw with this scheme.
    controlScheme: ColorScheme = MaterialTheme.colorScheme,
    onLyricsShownChange: (Boolean) -> Unit = {},
    // Whether a cover tap holds the player in Immersive; it is drawn by [backgroundStyle] already.
    immersiveByTap: Boolean = false,
    onImmersiveByTapChange: (Boolean) -> Unit = {},
    panelRequest: PlayerPanel? = null,
    onPanelRequestHandled: () -> Unit = {},
    viewModel: MusicPlayerViewModel = sharedMusicPlayerViewModel(),
    videoSwitch: MusicVideoSwitchViewModel = hiltViewModel(),
    artworkViewModel: AnimatedArtworkViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val animatedArtworkOn by artworkViewModel.isEnabled.collectAsState()
    val artistScope = rememberCoroutineScope()
    val positionState = viewModel.currentPositionMs.collectAsState()
    val density = LocalDensity.current
    val colorScheme = MaterialTheme.colorScheme
    val lyricsAccent = lyricsAccentColor(lyricsColour, colorScheme, controlScheme)

    val thumbnailUrl = uiState.currentTrack?.highResThumbnailUrl ?: track.highResThumbnailUrl
    val sheets = remember { FullPlayerSheetState() }
    var previewDirection by remember { mutableStateOf<SkipDirection?>(null) }
    val musicPlayer by EnhancedMusicPlayerManager.playerInstance.collectAsState()
    val videoSwitchEnabled by videoSwitch.isEnabled.collectAsState()
    val videoMode by videoSwitch.videoMode.collectAsState()
    val videoLoading by videoSwitch.isLoading.collectAsState()
    var videoShowing by remember { mutableStateOf(false) }
    // The surface mounts only on the open player: mounting it is what makes the service decode video.
    val videoPlayer = musicPlayer?.takeIf { videoSwitchEnabled && videoMode && isPlayerSheetExpanded }

    val previousTrack = uiState.queue.getOrNull(uiState.currentQueueIndex - 1)
    val nextTrack = uiState.queue.getOrNull(uiState.currentQueueIndex + 1)
    val previewTrack =
        when (previewDirection) {
            SkipDirection.NEXT -> nextTrack
            SkipDirection.PREVIOUS -> previousTrack
            null -> null
        }

    // Both the hold-press preview and the artwork drag carousel swap the background art too,
    // so the immersive/blur backdrops track whatever cover the user is currently peeking at.
    var artworkDragPreview by remember { mutableStateOf<SkipDirection?>(null) }
    LaunchedEffect(thumbnailUrl) { artworkDragPreview = null }
    val backgroundPreviewTrack =
        when (artworkDragPreview ?: previewDirection) {
            SkipDirection.NEXT -> nextTrack
            SkipDirection.PREVIOUS -> previousTrack
            null -> null
        }
    val backgroundThumbnailUrl = backgroundPreviewTrack?.highResThumbnailUrl ?: thumbnailUrl

    LaunchedEffect(musicPlayer) {
        SleepTimerManager.attachToPlayer(
            player = musicPlayer,
        ) {
            EnhancedMusicPlayerManager.player?.pause()
        }
    }

    var showLyricsSheet by remember { mutableStateOf(false) }
    var coverFullscreen by rememberSaveable { mutableStateOf(false) }
    val cover = rememberCoverTransition(coverFullscreen)
    DisposableEffect(showLyricsSheet) {
        onLyricsShownChange(showLyricsSheet)
        onDispose { onLyricsShownChange(false) }
    }

    FullPlayerSheets(sheets, uiState.currentTrack, isPlayerSheetExpanded)

    NowPlayingEffects(track, isPlayerSheetExpanded, viewModel)

    val queueSwipes by viewModel.queueSwipes.collectAsState()
    val queueActions = rememberPlayerQueueActions(viewModel, sheets)

    val immersiveBackground = backgroundStyle == MusicPlayerBackgroundStyle.IMMERSIVE
    var lyricsInPlace by rememberSaveable { mutableStateOf(false) }
    val displayTitle = previewTrack?.title ?: uiState.currentTrack?.title ?: track.title
    val displayArtist = previewTrack?.artist ?: uiState.currentTrack?.artist ?: track.artist

    val panes = rememberPlayerPanes()
    val layout =
        musicPlayerLayoutFor(LocalWindowSizeClass.current, LocalWindowIsLandscape.current).let {
            // The side pane needs two partitions; a window the scaffold keeps to one splits instead.
            if (it == MusicPlayerLayout.WIDE && !panes.showsSidePane) MusicPlayerLayout.SPLIT else it
        }
    val isWide = layout == MusicPlayerLayout.WIDE
    val inPlaceAvailable = inPlaceLyricsAvailable(inPlaceLyrics, layout)
    val lyricsInPlaceShown = lyricsInPlace && inPlaceAvailable
    val coverLyrics = rememberLyricsOnCoverState()
    LyricsOnCoverEffects(coverLyrics, lyricsInPlaceShown, visible = isPlayerSheetExpanded && !showLyricsSheet)
    var sidePaneTab by rememberSaveable { mutableStateOf(PlayerSidePaneTab.UP_NEXT) }
    val selectSidePaneTab: (PlayerSidePaneTab) -> Unit = { tab ->
        if (tab == PlayerSidePaneTab.LYRICS) uiState.currentTrack?.let { viewModel.ensureLyricsLoaded(it) }
        sidePaneTab = tab
    }
    val openLyricsSheet = {
        uiState.currentTrack?.let { viewModel.ensureLyricsLoaded(it) }
        showLyricsSheet = true
    }
    val showLyricsInPlace = {
        uiState.currentTrack?.let { viewModel.ensureLyricsLoaded(it) }
        lyricsInPlace = true
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().musicPlayerKeyboardShortcuts(isPlayerSheetExpanded && !sheets.sleepTimer, viewModel),
    ) {
        // A camera cutout counts as well as the bars: on a flip phone's cover screen it can sit where the buttons go (#2749).
        val bottomInset =
            WindowInsets.navigationBars
                .union(WindowInsets.displayCutout)
                .asPaddingValues()
                .calculateBottomPadding()
        val topInset =
            WindowInsets.statusBars
                .union(WindowInsets.displayCutout)
                .asPaddingValues()
                .calculateTopPadding()
        val bottomInsetPx = with(density) { bottomInset.toPx() }

        val lyricLineRoom = lyricLineHasRoom(lyricLine, layout)
        val reservedHeight =
            topInset + 56.dp + 32.dp + 32.dp + 20.dp + 72.dp + 64.dp + lyricLineSpace(lyricLineRoom) + bottomInset
        val availableForArtwork = maxHeight - reservedHeight
        val columnWidth = if (layout == MusicPlayerLayout.PORTRAIT_LARGE) min(maxWidth, PortraitLargeMaxWidth) else maxWidth
        val artworkMaxWidth = columnWidth - (PlayerHorizontalPadding * 2)
        val artworkSize = min(availableForArtwork, artworkMaxWidth).coerceAtLeast(160.dp)

        val queueState =
            rememberQueuePullUpState(
                enabled = isPlayerSheetExpanded && !isWide,
                hiddenY = constraints.maxHeight.toFloat() + bottomInsetPx,
            )
        LaunchedEffect(isPlayerSheetExpanded) {
            if (!isPlayerSheetExpanded) {
                showLyricsSheet = false
                onImmersiveByTapChange(false)
            }
        }
        PlayerPanelRequestEffect(panelRequest, isPlayerSheetExpanded, onPanelRequestHandled) { panel ->
            val queue = panel == PlayerPanel.QUEUE
            val tab = if (queue) PlayerSidePaneTab.UP_NEXT else PlayerSidePaneTab.LYRICS
            if (isWide) {
                selectSidePaneTab(tab)
            } else if (queue) {
                queueState.open()
            } else if (inPlaceAvailable) {
                showLyricsInPlace()
            } else {
                openLyricsSheet()
            }
        }
        val queueCoversArtwork by remember(queueState) { derivedStateOf { queueState.fraction() > QUEUE_COVERS_ARTWORK } }
        val playerCovered = queueCoversArtwork || coverFullscreen
        val artworkAtStart = isWide || layout == MusicPlayerLayout.SPLIT
        val coverOverPlayerArt = coverSharesBackground(backgroundStyle, artworkAtStart, colorScheme.surface.luminance() > 0.5f)
        val animatedArtwork =
            rememberAnimatedArtwork(
                track = uiState.currentTrack,
                // Immersive mode plays it as the background, so hiding the artwork box does not hide it there.
                allowed = videoPlayer == null && (immersiveBackground || cover.composed || !hideArtwork),
                running =
                    isPlayerSheetExpanded && !sheetDragged && !showLyricsSheet && !queueCoversArtwork &&
                        (!lyricsInPlaceShown || loopShowsUnderLyrics(immersiveBackground, lyricsBackdrop)),
                // Whole cover plays the square loop, which lands on the uncropped still.
                tallSpace = immersiveBackground && !artworkAtStart && immersiveArt.look == ImmersiveArtworkLook.FILL,
                shown = artworkDragPreview == null && previewDirection == null,
                moveSignal = cover.open,
                viewModel = artworkViewModel,
            )

        val onLyricsButton = {
            when {
                isWide -> selectSidePaneTab(PlayerSidePaneTab.LYRICS)
                lyricsInPlaceShown -> lyricsInPlace = false
                inPlaceAvailable -> showLyricsInPlace()
                else -> openLyricsSheet()
            }
        }
        val lyricLineSlot =
            nowPlayingLyricLineSlot(
                hasRoom = lyricLineRoom,
                viewModel = viewModel,
                isPlaying = uiState.isPlaying,
                positionState = positionState,
                active = lyricLineActive(isPlayerSheetExpanded, showLyricsSheet || lyricsInPlaceShown, playerCovered, videoShowing),
                showLine = !lyricsInPlaceShown,
                onClick = onLyricsButton,
            )
        val slots =
            nowPlayingSlots(
                uiState = uiState,
                viewModel = viewModel,
                videoSwitch = videoSwitch,
                videoSwitchEnabled = videoSwitchEnabled,
                videoMode = videoMode,
                hideTitle = hideTitle,
                compactTopBar = layout == MusicPlayerLayout.SPLIT,
                accentTitle = accentTitle,
                expanded = isPlayerSheetExpanded,
                contentColorScheme = colorScheme,
                controlScheme = controlScheme,
                artwork =
                    NowPlayingArtworkSlot(
                        immersive = immersiveBackground,
                        thumbnailUrl = thumbnailUrl,
                        previousTrack = previousTrack,
                        nextTrack = nextTrack,
                        hideArtwork = hideArtwork,
                        // Spinners in the warm, collapsed tree animate at alpha 0 otherwise.
                        isLoading = (uiState.isLoading || videoLoading) && isPlayerSheetExpanded,
                        videoShowing = videoShowing,
                        videoPlayer = videoPlayer,
                        animatedArtwork = animatedArtwork.placedAt(coverOverPlayerArt || !cover.holdsLoop),
                        tapAction = coverTapAction(coverTap, videoShowing, immersiveBackground, immersiveByTap),
                        onTapAction = { action ->
                            when (action) {
                                CoverTapAction.FULLSCREEN -> coverFullscreen = true
                                CoverTapAction.IMMERSIVE_ON -> onImmersiveByTapChange(true)
                                CoverTapAction.IMMERSIVE_OFF -> onImmersiveByTapChange(false)
                            }
                        },
                        onDragPreviewChange = { artworkDragPreview = it },
                        onVideoShowingChange = { videoShowing = it },
                    ),
                previewDirection = previewDirection,
                onPreviewDirectionChange = { previewDirection = it },
                previewTrack = previewTrack,
                title = displayTitle,
                artist = displayArtist,
                animating = isPlayerSheetExpanded && !showLyricsSheet && !playerCovered,
                transport = transport,
                positionState = positionState,
                sheets = sheets,
                artistScope = artistScope,
                actions =
                    NowPlayingActionSlot(
                        buttons = rowButtons,
                        style = buttonStyle,
                        // Wide windows show lyrics and the queue in the side pane, so the buttons pick its tab.
                        lyricsActive = if (isWide) sidePaneTab == PlayerSidePaneTab.LYRICS else showLyricsSheet || lyricsInPlaceShown,
                        queueActive = isWide && sidePaneTab == PlayerSidePaneTab.UP_NEXT,
                        animatedArtwork = animatedArtworkOn,
                        onLyricsClick = onLyricsButton,
                        onQueueClick = { if (isWide) selectSidePaneTab(PlayerSidePaneTab.UP_NEXT) else queueState.open() },
                        onAnimatedArtworkClick = artworkViewModel::toggleFromPlayer,
                    ),
                headerTrailing =
                    if (lyricsInPlaceShown) {
                        { LyricsOnCoverButtons(coverLyrics, style = buttonStyle, plainPlay = transport.plainPlay) }
                    } else {
                        null
                    },
                headerLeading =
                    if (inPlaceAvailable && !hideArtwork) {
                        { LyricsCoverThumbnail(lyricsInPlaceShown, thumbnailUrl) { lyricsInPlace = false } }
                    } else {
                        null
                    },
            )

        val hideArtGround =
            rememberInPlaceLyricsGround(
                style = uiState.lyricsBackground,
                artworkUrl = thumbnailUrl,
                baseColor = palette.base,
                enabled = lyricsInPlaceShown && immersiveBackground && lyricsBackdrop == LyricsBackdrop.HIDE_ART,
            )
        val lyricsActive = inPlaceLyricsActive(isPlayerSheetExpanded, lyricsInPlaceShown, showLyricsSheet, queueCoversArtwork)
        val lyricsDim =
            animateFloatAsState(
                targetValue = if (lyricsInPlaceShown) inPlaceLyricsDim(lyricsBackdrop) else 0f,
                animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                label = "inPlaceLyricsDim",
            )
        PlayerBackground(
            thumbnailUrl = backgroundThumbnailUrl,
            style = backgroundStyle,
            backdrop = backdrop,
            artworkAtStart = artworkAtStart,
            animatedArtwork = animatedArtwork.takeIf { immersiveBackground }.placedAt(coverOverPlayerArt || !cover.holdsLoop),
            preloadCovers =
                listOfNotNull(nextTrack?.highResThumbnailUrl, previousTrack?.highResThumbnailUrl)
                    .takeIf { immersiveBackground && isPlayerSheetExpanded }
                    .orEmpty(),
            trackId = track.videoId,
            motionRunning = isPlayerSheetExpanded && uiState.isPlaybackActive && !showLyricsSheet && !playerCovered,
            dim = { lyricsDim.value },
            dimWithScrim = lyricsBackdrop == LyricsBackdrop.DIM_ART,
            hiddenArt = { InPlaceLyricsGroundLayer(hideArtGround, running = lyricsActive && !sheetDragged && uiState.isPlaying) },
            immersiveArt = immersiveArt,
        )

        val sideSwipes =
            rememberMusicSideSwipes(layout, isPlayerSheetExpanded) {
                queueState.fraction() > 0f || showLyricsSheet || lyricsInPlaceShown
            }
        val pullUpQueue = Modifier.musicSideSwipes(sideSwipes).queuePullUpGesture(queueState, enabled = isPlayerSheetExpanded && !isWide)
        val paneLyricsBackdrop =
            if (immersiveBackground && lyricsBackdrop == LyricsBackdrop.HIDE_ART) hideArtGround.backdrop else lyricsBackdrop(palette.base)
        val inPlaceLyricsContent: @Composable (Modifier) -> Unit = { modifier ->
            NowPlayingLyricsInPlace(
                uiState = uiState,
                viewModel = viewModel,
                accentColor = lyricsAccent,
                backdropColor = paneLyricsBackdrop,
                artworkUrl = thumbnailUrl,
                positionState = positionState,
                active = lyricsActive,
                menuState = coverLyrics.menu,
                onOpenLyricsPage = openLyricsSheet,
                modifier = modifier,
            )
        }
        Box(Modifier.fillMaxSize().coverHidesPlayer(cover)) {
            when (layout) {
                MusicPlayerLayout.COMPACT -> {
                    CompactPlayerLayout(
                        slots = slots,
                        artworkSize = artworkSize,
                        queueFraction = queueState::fraction,
                        bottomInset = bottomInset,
                        modifier = pullUpQueue,
                        lyrics = inPlaceLyricsContent.takeIf { lyricsInPlaceShown },
                        lyricLine = lyricLineSlot,
                        controlsFolded = lyricsInPlaceShown && coverLyrics.expanded,
                    )
                }

                MusicPlayerLayout.PORTRAIT_LARGE -> {
                    CompactPlayerLayout(
                        slots = slots,
                        artworkSize = artworkSize,
                        queueFraction = queueState::fraction,
                        bottomInset = bottomInset,
                        modifier = Modifier.align(Alignment.TopCenter).widthIn(max = PortraitLargeMaxWidth).then(pullUpQueue),
                        lyricLine = lyricLineSlot,
                    )
                }

                MusicPlayerLayout.SPLIT -> {
                    SplitPlayerLayout(
                        slots = slots,
                        queueFraction = queueState::fraction,
                        modifier = pullUpQueue,
                        lyrics = inPlaceLyricsContent.takeIf { lyricsInPlaceShown },
                        lyricLine = lyricLineSlot,
                        controlsFolded = lyricsInPlaceShown && coverLyrics.expanded,
                    )
                }

                MusicPlayerLayout.WIDE -> {
                    WidePlayerLayout(slots, panes, immersive = immersiveBackground) { modifier ->
                        NowPlayingSidePane(
                            tab = sidePaneTab,
                            onTabChange = selectSidePaneTab,
                            onOpenFullLyrics = openLyricsSheet,
                            lyricsBackdrop = paneLyricsBackdrop,
                            lyricsAccent = lyricsAccent,
                            uiState = uiState,
                            viewModel = viewModel,
                            positionState = positionState,
                            isPlayerSheetExpanded = isPlayerSheetExpanded,
                            showLyricsSheet = showLyricsSheet,
                            queueSwipes = queueSwipes,
                            queueActions = queueActions,
                            modifier = modifier,
                        )
                    }
                }
            }
        }

        MusicSideSwipeHud(sideSwipes)
        val queueSheetModifier =
            if (layout == MusicPlayerLayout.PORTRAIT_LARGE) {
                Modifier.align(Alignment.TopCenter).widthIn(max = PortraitLargeQueueMaxWidth)
            } else {
                Modifier
            }
        NowPlayingQueueSheet(queueState, uiState, queueSwipes, queueActions, queueSheetModifier)

        NowPlayingOverlays(
            track = track,
            uiState = uiState,
            viewModel = viewModel,
            thumbnailUrl = thumbnailUrl,
            palette = palette,
            animatedArtwork = animatedArtwork.takeUnless { coverOverPlayerArt }.placedAt(cover.holdsLoop),
            immersiveArt = immersiveArt,
            controlScheme = controlScheme,
            lyricsAccent = lyricsAccent,
            positionState = positionState,
            layout = layout,
            expanded = isPlayerSheetExpanded,
            videoShowing = videoShowing,
            sheets = sheets,
            lyricsSheetShown = showLyricsSheet,
            onLyricsSheetDismiss = { showLyricsSheet = false },
            cover = cover,
            coverOverPlayerArt = coverOverPlayerArt,
            onCoverDismiss = { coverFullscreen = false },
            onOpenLyrics = openLyricsSheet,
        )
    }
}

// Past this the queue sheet hides the artwork, so nothing behind it needs to move.
private const val QUEUE_COVERS_ARTWORK = 0.95f

/** Upright tablets keep the phone column, centred at this width. */
private val PortraitLargeMaxWidth = 600.dp
private val PortraitLargeQueueMaxWidth = 640.dp
