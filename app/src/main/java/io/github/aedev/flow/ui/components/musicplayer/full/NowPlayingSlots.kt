package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.media3.common.Player
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.SleepTimerManager
import io.github.aedev.flow.ui.components.musicplayer.common.MusicTransport
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerProgressSlider
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerRowState
import io.github.aedev.flow.ui.components.shared.SkipDirection
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import io.github.aedev.flow.ui.screens.music.MusicVideoSwitchViewModel
import kotlinx.coroutines.CoroutineScope

/**
 * The pieces of the now-playing surface. Each layout decides where they go; the pieces never know
 * which layout they are in. Every slot takes the modifier the layout sizes and places it with.
 */
@Immutable
internal class NowPlayingSlots(
    val topBar: @Composable (Modifier) -> Unit,
    val artwork: @Composable (Modifier) -> Unit,
    val header: @Composable (Modifier) -> Unit,
    val progress: @Composable (Modifier) -> Unit,
    val controls: @Composable (Modifier) -> Unit,
    val actions: @Composable (Modifier) -> Unit,
)

/** What the artwork slot shows and how it answers a drag or a tap. */
internal class NowPlayingArtworkSlot(
    val immersive: Boolean,
    val thumbnailUrl: String,
    val previousTrack: MusicTrack?,
    val nextTrack: MusicTrack?,
    val hideArtwork: Boolean,
    val isLoading: Boolean,
    val videoShowing: Boolean,
    val videoPlayer: Player?,
    val animatedArtwork: (@Composable () -> Unit)?,
    val tapAction: CoverTapAction?,
    val onTapAction: (CoverTapAction) -> Unit,
    val onDragPreviewChange: (SkipDirection?) -> Unit,
    val onVideoShowingChange: (Boolean) -> Unit,
)

/** What the action row shows lit and what its lyrics and queue buttons open. */
internal class NowPlayingActionSlot(
    val buttons: List<PlayerRowButton>,
    val style: MusicButtonStyle,
    val lyricsActive: Boolean,
    val queueActive: Boolean,
    val animatedArtwork: Boolean,
    val onLyricsClick: () -> Unit,
    val onQueueClick: () -> Unit,
    val onAnimatedArtworkClick: () -> Unit,
)

internal fun nowPlayingSlots(
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    videoSwitch: MusicVideoSwitchViewModel,
    videoSwitchEnabled: Boolean,
    videoMode: Boolean,
    hideTitle: Boolean,
    compactTopBar: Boolean,
    accentTitle: Boolean,
    expanded: Boolean,
    contentColorScheme: ColorScheme,
    controlScheme: ColorScheme,
    artwork: NowPlayingArtworkSlot,
    previewDirection: SkipDirection?,
    onPreviewDirectionChange: (SkipDirection?) -> Unit,
    previewTrack: MusicTrack?,
    title: String,
    artist: String,
    // False while the player can't be seen: collapsed, under the lyrics sheet or covered.
    animating: Boolean,
    transport: MusicTransport,
    positionState: State<Long>,
    sheets: FullPlayerSheetState,
    artistScope: CoroutineScope,
    actions: NowPlayingActionSlot,
    headerTrailing: (@Composable () -> Unit)? = null,
    headerLeading: (@Composable () -> Unit)? = null,
): NowPlayingSlots =
    NowPlayingSlots(
        topBar = { modifier ->
            PlayerTopBar(
                playingFrom = uiState.playingFrom,
                showTitle = !hideTitle,
                compact = compactTopBar,
                modifier = modifier,
                contentColor = contentColorScheme.onSurface,
                modeSwitch =
                    if (videoSwitchEnabled) {
                        {
                            PlayerModeSwitch(
                                showsVideo = videoMode,
                                onSelect = videoSwitch::select,
                                plain =
                                    actions.style != MusicButtonStyle.MODERN,
                            )
                        }
                    } else {
                        null
                    },
            )
        },
        artwork = { modifier ->
            NowPlayingArtwork(
                immersive = artwork.immersive,
                isPlaying = uiState.isPlaybackActive,
                thumbnailUrl = artwork.thumbnailUrl,
                previousTrack = artwork.previousTrack,
                nextTrack = artwork.nextTrack,
                previewDirection = previewDirection,
                isLoading = artwork.isLoading,
                hideArtwork = artwork.hideArtwork,
                videoShowing = artwork.videoShowing,
                videoPlayer = artwork.videoPlayer,
                animatedArtwork = artwork.animatedArtwork,
                viewModel = viewModel,
                onDragPreviewChange = artwork.onDragPreviewChange,
                onVideoShowingChange = artwork.onVideoShowingChange,
                tapAction = artwork.tapAction,
                onTapAction = artwork.onTapAction,
                modifier = modifier,
            )
        },
        header = { modifier ->
            NowPlayingHeader(
                title = title,
                artist = artist,
                track = previewTrack ?: uiState.currentTrack,
                uiState = uiState,
                animateTrackText = animating && uiState.isPlaybackActive,
                controlScheme = controlScheme,
                viewModel = viewModel,
                sheets = sheets,
                artistScope = artistScope,
                modifier = modifier,
                rowButtons = actions.buttons,
                plainActions = actions.style != MusicButtonStyle.MODERN,
                accentTitle = accentTitle,
                trailing = headerTrailing,
                leading = headerLeading,
            )
        },
        progress = { modifier ->
            MaterialTheme(colorScheme = controlScheme) {
                PlayerProgressSlider(
                    positionProvider = { positionState.value },
                    duration = uiState.duration,
                    onSeekTo = { viewModel.seekTo(it) },
                    onSeekStart = viewModel::armSeek,
                    // The tree stays composed while collapsed (warm for a jank-free expand) and under the
                    // lyrics sheet and the queue, so the squiggly/wavy per-frame wave animations must stop
                    // when nobody can see them; they otherwise burn a frame budget for the whole session.
                    isPlaying = uiState.isPlaying && animating,
                    modifier = modifier,
                )
            }
        },
        controls = { modifier ->
            MaterialTheme(colorScheme = controlScheme) {
                NowPlayingTransport(
                    style = actions.style,
                    split = transport.split,
                    plainPlay = transport.plainPlay,
                    uiState = uiState,
                    isBuffering = uiState.isBuffering && expanded,
                    viewModel = viewModel,
                    onPreviewDirectionChange = onPreviewDirectionChange,
                    modifier = modifier,
                )
            }
        },
        actions = { modifier ->
            MaterialTheme(colorScheme = controlScheme) {
                PlayerActionRow(
                    // A local file can't be downloaded, so its row leaves that out as the title does.
                    buttons =
                        if (LocalMediaIds.isLocal(uiState.currentTrack?.videoId)) {
                            actions.buttons - PlayerRowButton.DOWNLOAD
                        } else {
                            actions.buttons
                        },
                    state =
                        PlayerRowState(
                            lyricsActive = actions.lyricsActive,
                            shuffleEnabled = uiState.shuffleEnabled,
                            repeatMode = uiState.repeatMode,
                            queueActive = actions.queueActive,
                            sleepTimerActive = SleepTimerManager.isActive,
                            liked = uiState.isLiked,
                            downloaded = uiState.downloadedTrackIds.contains(uiState.currentTrack?.videoId),
                            animatedArtwork = actions.animatedArtwork,
                        ),
                    onLyricsClick = actions.onLyricsClick,
                    onShuffleClick = { viewModel.toggleShuffle() },
                    onRepeatClick = { viewModel.toggleRepeat() },
                    onQueueClick = actions.onQueueClick,
                    sheets = sheets,
                    modifier = modifier,
                    style = actions.style,
                    onLikeClick = { viewModel.toggleLike() },
                    onDownloadClick = { viewModel.downloadTrack() },
                    onAnimatedArtworkClick = actions.onAnimatedArtworkClick,
                )
            }
        },
    )
