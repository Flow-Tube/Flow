package io.github.aedev.flow.ui.screens.player.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.state.EnhancedPlayerState
import io.github.aedev.flow.ui.components.videoplayer.PlayerDraggableState
import io.github.aedev.flow.ui.components.videoplayer.PlayerSheetValue
import io.github.aedev.flow.ui.components.videoplayer.motion.EXPANDED_SURFACES_MOUNT_FRACTION
import io.github.aedev.flow.ui.components.videoplayer.motion.EXPANDED_SURFACES_UNMOUNT_FRACTION
import io.github.aedev.flow.ui.screens.player.LiveChatSurface
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.state.PlayerLayoutMode
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.PlayerSheet
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.github.aedev.flow.ui.screens.player.state.expandsOnLoad
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/** How far a collapse has to move the video before the full controls hand over. */
private const val CONTROLS_HANDOFF_FRACTION = 0.01f

/**
 * Collapsing the sheet, or leaving fullscreen, drops every surface the expanded player owns. A zoom
 * belongs to the fullscreen it was made in, so leaving fullscreen also sets it back.
 */
@Composable
internal fun PlayerSheetCollapseSyncEffects(
    playerSheetState: PlayerDraggableState,
    screenState: PlayerScreenState,
    isFullscreenShown: Boolean,
    isTabletop: Boolean,
) {
    // A collapse hands the video to the mini player's controls: the full controls fade out as soon
    // as it starts instead of shrinking with the video, and come back only if the drag is called off.
    val collapsing by remember(playerSheetState) {
        derivedStateOf { playerSheetState.fraction > CONTROLS_HANDOFF_FRACTION }
    }
    var controlsBeforeCollapse by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(collapsing) {
        if (collapsing) {
            if (controlsBeforeCollapse == null && playerSheetState.currentValue == PlayerSheetValue.Expanded) {
                controlsBeforeCollapse = screenState.showControls
            }
            screenState.showControls = false
        } else {
            if (controlsBeforeCollapse == true) screenState.showControls = true
            controlsBeforeCollapse = null
        }
    }

    LaunchedEffect(playerSheetState.currentValue) {
        if (playerSheetState.currentValue == PlayerSheetValue.Collapsed) {
            controlsBeforeCollapse = null
            screenState.isFullscreen = false
            screenState.isFullscreenPortrait = false
            screenState.dismissMediaSheets()
            screenState.zoomScale = 1f
            screenState.zoomOffsetX = 0f
            screenState.zoomOffsetY = 0f
            screenState.showZoomIndicator = false
        }
    }

    LaunchedEffect(screenState.isFullscreen, isTabletop) {
        screenState.dismissMediaSheets()
        screenState.moreVideosDragY = 0f
    }

    // A released exit drag holds the video where the finger left it until the window has turned,
    // instead of snapping back to the centre for the length of the rotation.
    LaunchedEffect(isFullscreenShown, isTabletop) {
        screenState.exitDragOffsetY = 0f
        if (!isFullscreenShown || isTabletop) {
            screenState.zoomScale = 1f
            screenState.zoomOffsetX = 0f
            screenState.zoomOffsetY = 0f
        }
    }
}

/**
 * Reading comments or picking from the more videos row is interacting with this video, so the
 * autoplay countdown waits until that sheet or panel closes. A countdown that starts while one is
 * already open stays on screen and only ticks once it closes. The hold only applies while the app is in
 * front: comments left open behind a locked screen, the background or PiP keep composed, and
 * autoplay must still advance there.
 */
@Composable
internal fun AutoplayCommentsHoldEffect(
    screenState: PlayerScreenState,
    viewModel: VideoPlayerViewModel,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        combine(
            lifecycle.currentStateFlow,
            snapshotFlow { screenState.activeSheet.let { it is PlayerSheet.Comments || it == PlayerSheet.MoreVideos } },
        ) { state, browsing -> browsing && state.isAtLeast(Lifecycle.State.RESUMED) }
            .collect(viewModel::setAutoplayHold)
    }
    LaunchedEffect(viewModel, lifecycle) {
        combine(lifecycle.currentStateFlow, snapshotFlow { screenState.writingComment }) { state, writing ->
            writing && state.isAtLeast(Lifecycle.State.RESUMED)
        }.distinctUntilChanged().collect(viewModel::setWritingHold)
    }
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.setAutoplayHold(false)
            viewModel.setWritingHold(false)
        }
    }
}

/**
 * Live chat is a poll loop, so it only runs while a surface is actually showing it: the sheet or
 * side panel the user raised, or the wide layout's detail column. The expanded player keeps those
 * surfaces composed once opened, so composition alone is not evidence anyone is watching, and an
 * open chat behind the background, a locked screen or PiP is not on screen either.
 */
@Composable
internal fun LiveChatVisibilityEffect(
    playerSheetState: PlayerDraggableState,
    screenState: PlayerScreenState,
    layoutMode: PlayerLayoutMode,
    viewModel: VideoPlayerViewModel,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, layoutMode, lifecycle) {
        combine(
            lifecycle.currentStateFlow,
            snapshotFlow {
                screenState.activeSheet is PlayerSheet.LiveChat ||
                    (
                        layoutMode == PlayerLayoutMode.WIDE &&
                            screenState.showLiveChatPanel &&
                            playerSheetState.currentValue == PlayerSheetValue.Expanded
                    )
            },
        ) { state, chatShown ->
            val inFront = state.isAtLeast(Lifecycle.State.RESUMED)
            LiveChatSurface(panelVisible = chatShown && inFront, inFront = inFront)
        }.collect(viewModel::setLiveChatSurface)
    }
}

@Composable
internal fun AutomaticFullscreenEffect(
    isLandscape: Boolean,
    isLargeWindow: Boolean,
    isTabletop: Boolean,
    isInPipMode: Boolean,
    windowShared: Boolean,
    playerSheetState: PlayerDraggableState,
    screenState: PlayerScreenState,
) {
    // Wait for the open from a thumbnail or mini player, and don't re-enter after an explicit Back.
    val tabletop = isTabletop && playerSheetState.currentValue == PlayerSheetValue.Expanded
    LaunchedEffect(tabletop, playerSheetState, screenState) {
        if (tabletop) snapshotFlow { playerSheetState.isSettled && playerSheetState.openOrigin == null }.first { it }
        screenState.followTabletop(tabletop)
    }

    LaunchedEffect(isLandscape, isLargeWindow, isInPipMode, windowShared, isTabletop) {
        val expanded = playerSheetState.currentValue == PlayerSheetValue.Expanded
        if (!isTabletop && landscapeOpensFullscreen(isLandscape, isLargeWindow, isInPipMode, windowShared, expanded)) {
            screenState.isFullscreen = true
        }
    }
}

/**
 * Whether a compact landscape window turns fullscreen on by itself. A split-screen or freeform
 * window is one the person sized, not a phone held sideways, so it keeps the player as it is (#2652).
 */
internal fun landscapeOpensFullscreen(
    isLandscape: Boolean,
    isLargeWindow: Boolean,
    isInPipMode: Boolean,
    windowShared: Boolean,
    isExpanded: Boolean,
): Boolean = isLandscape && !isLargeWindow && !isInPipMode && !windowShared && isExpanded

/**
 * Takes a video the viewer opened to fullscreen through the same switch as the fullscreen button,
 * once its sheet has finished opening and the player knows the video's shape: switching before the
 * shape is known would turn the window to landscape for a vertical video and straight back. A sheet
 * the viewer collapses first drops the request.
 */
@Composable
internal fun OpenInFullscreenEffect(
    videoId: String,
    requestedVideoId: String?,
    playerSheetState: PlayerDraggableState,
    screenState: PlayerScreenState,
    isInPipMode: Boolean,
    isVideoShapeKnown: () -> Boolean,
    onConsumed: (String) -> Unit,
) {
    val currentIsInPipMode by rememberUpdatedState(isInPipMode)
    val currentIsVideoShapeKnown by rememberUpdatedState(isVideoShapeKnown)
    LaunchedEffect(requestedVideoId, videoId) {
        if (requestedVideoId == null || requestedVideoId != videoId) return@LaunchedEffect
        var wasExpanded = false
        val expanded =
            snapshotFlow {
                val isExpanded = playerSheetState.currentValue == PlayerSheetValue.Expanded
                val opened = playerSheetState.isSettled && playerSheetState.openOrigin == null
                isExpanded to (isExpanded && opened && currentIsVideoShapeKnown())
            }.first { (isExpanded, ready) ->
                wasExpanded = wasExpanded || isExpanded
                ready || (wasExpanded && !isExpanded)
            }.first
        if (expanded && !currentIsInPipMode && (!screenState.isFullscreen || screenState.openedForTabletop)) {
            screenState.isFullscreenPortrait = false
            screenState.isFullscreen = true
        }
        onConsumed(requestedVideoId)
    }
}

/**
 * Reconciles the sheet anchor with the session the view model reports: a dismissed player
 * minimises, a fresh load expands, and a restored session resumes once the user expands it. A
 * video that started by itself while the user was in the mini player must not expand it.
 */
@Composable
internal fun PlayerSheetSessionEffects(
    playerSheetState: PlayerDraggableState,
    uiState: VideoPlayerUiState,
    viewModel: VideoPlayerViewModel,
    isInPipMode: Boolean,
    onMinimize: () -> Unit,
) {
    var autoAdvancedInMiniPlayer by remember { mutableStateOf(false) }

    // The PiP window draws the whole app, so minimising inside it would show the page behind the player.
    LaunchedEffect(uiState.shouldDismissPlayer, isInPipMode) {
        if (uiState.shouldDismissPlayer && !isInPipMode) {
            onMinimize()
            viewModel.resetDismissState()
        }
    }
    // A dismiss held back for PiP lands once the window is gone: composition is paused while
    // stopped, and waiting for the return would draw the expanded player for a frame first.
    val lifecycleOwner = LocalLifecycleOwner.current
    val minimize by rememberUpdatedState(onMinimize)
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP && viewModel.uiState.value.shouldDismissPlayer) {
                    minimize()
                    viewModel.resetDismissState()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        EnhancedPlayerManager.getInstance().autoAdvanceEvent.collect {
            autoAdvancedInMiniPlayer = playerSheetState.currentValue == PlayerSheetValue.Collapsed
        }
    }

    LaunchedEffect(uiState.isLoading) {
        if (
            expandsOnLoad(
                isLoading = uiState.isLoading,
                isRestoredSession = uiState.isRestoredSession,
                resumedInMiniPlayer = uiState.resumedInMiniPlayer,
                autoAdvancedInMiniPlayer = autoAdvancedInMiniPlayer,
                isCollapsed = playerSheetState.currentValue == PlayerSheetValue.Collapsed,
            )
        ) {
            playerSheetState.expand()
        }
        if (!uiState.isLoading) {
            if (uiState.resumedInMiniPlayer) {
                viewModel.clearResumedInMiniPlayer()
            }
            autoAdvancedInMiniPlayer = false
        }
    }

    LaunchedEffect(playerSheetState.currentValue) {
        if (playerSheetState.currentValue == PlayerSheetValue.Expanded && uiState.isRestoredSession) {
            viewModel.resumeRestoredSession()
        }
    }
}

/**
 * Composing or dropping the controls, subtitle, gesture and sponsor surfaces costs one long
 * frame. Doing it at the halfway point of the morph landed that frame inside the spring or
 * right under the finger, so both now wait until the sheet is fully at rest near an anchor.
 * While the surfaces are composed but the sheet is past halfway they are not placed, which
 * keeps the pop at the midpoint pixel-identical to mounting there.
 */
@Composable
internal fun rememberExpandedSurfacesMounted(
    playerSheetState: PlayerDraggableState,
    isMinimized: Boolean,
): State<Boolean> {
    val expandedSurfacesMounted = remember { mutableStateOf(!isMinimized) }
    LaunchedEffect(playerSheetState) {
        snapshotFlow {
            when {
                !playerSheetState.isSettled -> null
                playerSheetState.fraction > EXPANDED_SURFACES_UNMOUNT_FRACTION -> false
                playerSheetState.fraction < EXPANDED_SURFACES_MOUNT_FRACTION -> true
                else -> null
            }
        }.collect { verdict -> if (verdict != null) expandedSurfacesMounted.value = verdict }
    }
    return expandedSurfacesMounted
}

/**
 * Any of these tears down the gesture modifier (or restarts its pointer coroutine) without an
 * onDragCancel, so a drag in flight would otherwise strand the seek preview on screen and keep
 * the controls from ever auto-hiding again.
 */
@Composable
internal fun SeekDragResetEffect(
    screenState: PlayerScreenState,
    isMinimized: Boolean,
    isInPipMode: Boolean,
) {
    LaunchedEffect(screenState.isFullscreen, screenState.isTouchLocked, isMinimized, isInPipMode) {
        screenState.isSeekDragging = false
    }
}

@Composable
internal fun PlayerEndAndPipEffects(
    playerState: EnhancedPlayerState,
    playerSheetState: PlayerDraggableState,
    screenState: PlayerScreenState,
    isInPipMode: Boolean,
    isEnteringPip: Boolean,
    pipForcedFullscreen: MutableState<Boolean>,
) {
    // Controls drawn as the window shrinks end up in the PiP animation's first frames.
    LaunchedEffect(isEnteringPip) {
        if (isEnteringPip) screenState.showControls = false
    }

    LaunchedEffect(playerState.hasEnded, playerSheetState.currentValue, isInPipMode) {
        if (
            playerState.hasEnded &&
            playerSheetState.currentValue == PlayerSheetValue.Expanded &&
            !isInPipMode
        ) {
            screenState.showControls = true
        }
    }

    // Any way out of PiP gives back the fullscreen choice the viewer had before it. Waiting for a
    // portrait window left the forced fullscreen on for good when the phone was held sideways.
    LaunchedEffect(isInPipMode) {
        if (isInPipMode) {
            playerSheetState.expand()
            if (!screenState.isFullscreen) {
                pipForcedFullscreen.value = true
                screenState.isFullscreen = true
            }
            screenState.showControls = false
        } else if (pipForcedFullscreen.value) {
            pipForcedFullscreen.value = false
            screenState.isFullscreen = false
        }
    }
}
