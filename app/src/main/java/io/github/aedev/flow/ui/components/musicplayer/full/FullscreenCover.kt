package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MusicCoverTap
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.ui.components.musicplayer.common.PlayerBackdropColors
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerProgressSlider
import io.github.aedev.flow.ui.components.musicplayer.lyrics.PlayerLyricLine
import io.github.aedev.flow.ui.components.shared.MediaPlaybackControls
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import io.github.aedev.flow.ui.utils.rememberIsInPipMode
import kotlinx.coroutines.delay
import kotlin.math.abs

/** How long the controls stay over the full-screen cover after the last touch while music plays. */
internal const val COVER_CONTROLS_HIDE_MS = 4_000L

/** When the controls over the full-screen cover hide by themselves: shown, playing and not being touched. */
internal fun coverControlsHideDelay(
    controlsShown: Boolean,
    isPlaying: Boolean,
    touching: Boolean,
): Long? = COVER_CONTROLS_HIDE_MS.takeIf { controlsShown && isPlaying && !touching }

/** A tap on the cover opens it full screen only when that is the chosen action and no music video plays there. */
internal fun coverTapOpensFullscreen(
    tap: MusicCoverTap,
    videoShowing: Boolean,
): Boolean = tap == MusicCoverTap.FULLSCREEN && !videoShowing

/** The full-screen cover closes when the player collapses, a music video starts or the app goes to picture-in-picture. */
internal fun fullscreenCoverStays(
    expanded: Boolean,
    videoShowing: Boolean,
    inPip: Boolean,
): Boolean = expanded && !videoShowing && !inPip

/**
 * The cover as large as the screen allows, over the player's blurred ground, with the line being
 * sung under it. A tap on the line opens the lyrics; any other tap shows or hides the seek bar and
 * transport, which hide by themselves after a few seconds while music plays. Back, the arrow or a
 * swipe down close it; a side swipe skips.
 */
@Composable
internal fun FullscreenCover(
    thumbnailUrl: String?,
    backdrop: PlayerBackdropColors,
    controlScheme: ColorScheme,
    splitTransport: Boolean,
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    positionState: State<Long>,
    expanded: Boolean,
    videoShowing: Boolean,
    onDismiss: () -> Unit,
    onOpenLyrics: () -> Unit,
) {
    val inPip = rememberIsInPipMode()
    val stays = fullscreenCoverStays(expanded, videoShowing, inPip)
    LaunchedEffect(stays) { if (!stays) onDismiss() }
    BackHandler(onBack = onDismiss)
    HiddenSystemBarsEffect()

    var controlsShown by remember { mutableStateOf(true) }
    var touching by remember { mutableStateOf(false) }
    LaunchedEffect(controlsShown, uiState.isPlaying, touching) {
        val wait = coverControlsHideDelay(controlsShown, uiState.isPlaying, touching) ?: return@LaunchedEffect
        delay(wait)
        controlsShown = false
    }
    val controlsAlpha =
        animateFloatAsState(
            targetValue = if (controlsShown) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "coverControls",
        )
    val lines by rememberLyricLineLines(viewModel)
    val positionKey by rememberLyricLinePositionKey(positionState)

    val density = LocalDensity.current
    val dismissDistance = with(density) { DismissDistance.toPx() }
    val skipDistance = with(density) { SkipDistance.toPx() }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val settleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dragY }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touching = true
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                        } while (event.changes.any { it.pressed })
                        touching = false
                    }
                }.pointerInput(Unit) { detectTapGestures { controlsShown = !controlsShown } }
                .draggable(
                    state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                    orientation = Orientation.Vertical,
                    onDragStopped = {
                        if (dragY > dismissDistance) {
                            onDismiss()
                        } else {
                            animate(dragY, 0f, animationSpec = settleSpec) { value, _ -> dragY = value }
                        }
                    },
                ).draggable(
                    state = rememberDraggableState { delta -> dragX += delta },
                    orientation = Orientation.Horizontal,
                    onDragStopped = {
                        when {
                            abs(dragX) < skipDistance -> Unit
                            dragX < 0f -> viewModel.skipToNext()
                            else -> viewModel.skipToPrevious()
                        }
                        dragX = 0f
                    },
                ),
    ) {
        PlayerBackground(thumbnailUrl = thumbnailUrl, style = MusicPlayerBackgroundStyle.BLUR, backdrop = backdrop)
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = PlayerHorizontalPadding),
        ) {
            Spacer(Modifier.height(TopRoom))
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(min(maxWidth, maxHeight)).clip(RoundedCornerShape(PlayerArtworkCornerRadius)),
                )
            }
            lines?.let { shown ->
                PlayerLyricLine(
                    lyrics = shown,
                    isPlaying = uiState.isPlaying,
                    positionKey = positionKey,
                    modifier =
                        Modifier.padding(top = 16.dp).clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.lyrics),
                            onClick = onOpenLyrics,
                        ),
                )
            }
            Box(modifier = Modifier.padding(top = 16.dp, bottom = 16.dp)) {
                MaterialTheme(colorScheme = controlScheme) {
                    Column(
                        modifier =
                            Modifier
                                .graphicsLayer { alpha = controlsAlpha.value }
                                .then(if (controlsShown) Modifier else Modifier.clearAndSetSemantics { }),
                    ) {
                        PlayerProgressSlider(
                            positionProvider = { positionState.value },
                            duration = uiState.duration,
                            onSeekTo = { viewModel.seekTo(it) },
                            isPlaying = uiState.isPlaying && controlsShown,
                        )
                        Spacer(Modifier.height(16.dp))
                        MediaPlaybackControls(
                            isPlaying = uiState.isPlaying,
                            isBuffering = uiState.isBuffering && controlsShown,
                            onPreviousClick = { viewModel.skipToPrevious() },
                            onPlayPauseToggle = { viewModel.togglePlayPause() },
                            onNextClick = { viewModel.skipToNext() },
                            split = splitTransport,
                        )
                    }
                }
                if (!controlsShown) {
                    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { controlsShown = true } })
                }
            }
        }
        if (controlsShown) {
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 8.dp, top = 8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.music_cover_fullscreen_close),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** Hides the status and navigation bars while the cover is full screen; a swipe from the edge shows them for a moment. */
@Composable
private fun HiddenSystemBarsEffect() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val behavior = controller.systemBarsBehavior
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = behavior
        }
    }
}

private val TopRoom = 56.dp
private val DismissDistance = 120.dp
private val SkipDistance = 96.dp
