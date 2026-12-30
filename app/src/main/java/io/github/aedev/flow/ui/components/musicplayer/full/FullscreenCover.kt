package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.ImmersiveArtworkLook
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import io.github.aedev.flow.ui.components.musicplayer.common.PlayerBackdropColors
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerProgressSlider
import io.github.aedev.flow.ui.components.musicplayer.lyrics.PlayerLyricLine
import io.github.aedev.flow.ui.components.shared.MediaRow
import io.github.aedev.flow.ui.components.shared.MediaRowDefaults
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import io.github.aedev.flow.ui.utils.rememberIsInPipMode
import kotlin.math.abs

/** The full-screen cover closes when the player collapses, a music video starts or the app goes to picture-in-picture. */
internal fun fullscreenCoverStays(
    expanded: Boolean,
    videoShowing: Boolean,
    inPip: Boolean,
): Boolean = expanded && !videoShowing && !inPip

/**
 * Whether the full-screen cover can show through to the player's own background: an Immersive player with dark
 * controls draws what the cover would, its motion loop included, so nothing moves (#2439). Only Fill in a landscape
 * window differs, as it grows from beside the details to the whole screen.
 */
internal fun coverSharesBackground(
    style: MusicPlayerBackgroundStyle,
    look: ImmersiveArtworkLook,
    artworkAtStart: Boolean,
    lightPlayer: Boolean,
): Boolean = style == MusicPlayerBackgroundStyle.IMMERSIVE && !lightPlayer && (!artworkAtStart || look != ImmersiveArtworkLook.FILL)

/**
 * How far the full-screen cover has opened, from 0 for the player to 1 for the cover. It stays on screen while
 * it closes, and only counts as [settled] once fully open, which is when the system bars may hide.
 */
@Stable
internal class CoverTransition(
    private val progress: Animatable<Float, AnimationVector1D>,
) {
    val fraction: Float get() = progress.value
    val open: Boolean get() = progress.targetValue == 1f
    val composed: Boolean by derivedStateOf { progress.targetValue == 1f || progress.value > 0f }
    val settled: Boolean by derivedStateOf { progress.targetValue == 1f && !progress.isRunning }

    // The one motion loop goes with whichever of the player and the cover is more visible, so neither shows
    // the still in its place while it is the one being looked at.
    val holdsLoop: Boolean by derivedStateOf { progress.value >= LOOP_HANDOVER }
}

@Composable
internal fun rememberCoverTransition(open: Boolean): CoverTransition {
    val progress = remember { Animatable(if (open) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(open) { progress.animateTo(if (open) 1f else 0f, spec) }
    return remember(progress) { CoverTransition(progress) }
}

/** The player under the opening cover slides down and fades, leaving the art behind it in place. */
internal fun Modifier.coverHidesPlayer(cover: CoverTransition): Modifier =
    graphicsLayer {
        val fraction = cover.fraction
        translationY = fraction * size.height * PLAYER_SLIDE_SHARE
        alpha = (1f - fraction).coerceIn(0f, 1f)
    }

/**
 * The artwork across the whole screen in the Immersive look, its motion loop included, with the line
 * being sung, the song and the seek bar at the bottom and no buttons. A tap on the line opens the lyrics;
 * any other tap, Back or a swipe down returns to the player, and a side swipe skips.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FullscreenCover(
    cover: CoverTransition,
    // False while the player's own Immersive background shows through, see [coverSharesBackground].
    ownBackground: Boolean,
    // The window is landscape, so every look but Fill keeps the art at its start side as the player does.
    artworkAtStart: Boolean,
    thumbnailUrl: String?,
    backdrop: PlayerBackdropColors,
    animatedArtwork: (@Composable () -> Unit)?,
    immersiveArt: ImmersiveArt,
    controlScheme: ColorScheme,
    lyricLine: Boolean,
    lyricLineColor: Color,
    titleColor: Color,
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    positionState: State<Long>,
    expanded: Boolean,
    videoShowing: Boolean,
    onDismiss: () -> Unit,
    onOpenLyrics: () -> Unit,
    // The lyrics sheet is open over the cover: it takes Back and touches, shows the bars, and nothing here animates.
    underSheet: Boolean = false,
) {
    val inPip = rememberIsInPipMode()
    val stays = fullscreenCoverStays(expanded, videoShowing, inPip)
    LaunchedEffect(stays) { if (!stays) onDismiss() }
    val interactive = cover.open && !underSheet
    BackHandler(enabled = interactive, onBack = onDismiss)
    if (cover.settled && !underSheet) HiddenSystemBarsEffect()

    val lines by rememberLyricLineLines(viewModel)
    val positionKey by rememberLyricLinePositionKey(positionState)
    val track = uiState.currentTrack
    val artStaysAtStart = artworkAtStart && immersiveArt.look != ImmersiveArtworkLook.FILL

    val density = LocalDensity.current
    val dismissDistance = with(density) { DismissDistance.toPx() }
    val skipDistance = with(density) { SkipDistance.toPx() }
    val contentSlide = with(density) { ContentSlide.toPx() }
    var dragY by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val settleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dragY }
                .clickable(
                    enabled = interactive,
                    interactionSource = null,
                    indication = null,
                    onClickLabel = stringResource(R.string.music_cover_fullscreen_close),
                    onClick = onDismiss,
                ).draggable(
                    state = rememberDraggableState { delta -> dragY = (dragY + delta).coerceAtLeast(0f) },
                    orientation = Orientation.Vertical,
                    enabled = interactive,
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
                    enabled = interactive,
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
        if (ownBackground) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.fraction.coerceIn(0f, 1f) }) {
                PlayerBackground(
                    thumbnailUrl = thumbnailUrl,
                    style = MusicPlayerBackgroundStyle.IMMERSIVE,
                    backdrop = backdrop,
                    artworkAtStart = artStaysAtStart,
                    animatedArtwork = animatedArtwork,
                    motionRunning = cover.settled && uiState.isPlaying && !underSheet,
                    immersiveArt = immersiveArt,
                )
            }
        }
        // Beside the player the shade lies on the details side only, and the text here runs under the art too.
        if (artStaysAtStart && immersiveArt.shade) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.fraction.coerceIn(0f, 1f) }.coverTextShade())
        }
        // Insets that ignore the hidden bars, so nothing jumps when they hide after the cover opens.
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout))
                    .padding(bottom = 16.dp)
                    .graphicsLayer {
                        val fraction = cover.fraction
                        alpha = fraction.coerceIn(0f, 1f)
                        translationY = (1f - fraction) * contentSlide
                    },
            verticalArrangement = Arrangement.Bottom,
        ) {
            lines?.takeIf { lyricLine }?.let { shown ->
                PlayerLyricLine(
                    lyrics = shown,
                    isPlaying = uiState.isPlaying,
                    positionKey = positionKey,
                    active = !underSheet,
                    color = lyricLineColor,
                    modifier =
                        Modifier.padding(horizontal = PlayerHorizontalPadding).clickable(
                            interactionSource = null,
                            indication = null,
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.lyrics),
                            onClick = onOpenLyrics,
                        ),
                )
            }
            MediaRow(
                title = track?.title.orEmpty(),
                subtitle = track?.artist,
                titleMaxLines = 1,
                titleStyle = MaterialTheme.typography.titleMedium,
                titleColor = titleColor,
                modifier = Modifier.padding(top = 8.dp, start = SongRowInset, end = SongRowInset),
                thumbnail = {
                    AsyncImage(
                        model = thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(SongRowThumbnailSize).clip(MaterialTheme.shapes.small),
                    )
                },
            )
            MaterialTheme(colorScheme = controlScheme) {
                PlayerProgressSlider(
                    positionProvider = { positionState.value },
                    duration = uiState.duration,
                    onSeekTo = { viewModel.seekTo(it) },
                    onSeekStart = viewModel::armSeek,
                    isPlaying = uiState.isPlaying && !underSheet,
                    modifier = Modifier.padding(horizontal = PlayerHorizontalPadding),
                )
            }
        }
    }
}

/** Hides the status and navigation bars while it is composed; a swipe from the edge shows them for a moment. */
@Composable
internal fun HiddenSystemBarsEffect() {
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

private const val PLAYER_SLIDE_SHARE = 0.35f
private const val LOOP_HANDOVER = 0.5f
private val ContentSlide = 96.dp
private val SongRowInset = PlayerHorizontalPadding - MediaRowDefaults.HorizontalPadding
private val SongRowThumbnailSize = 48.dp
private val DismissDistance = 120.dp
private val SkipDistance = 96.dp
