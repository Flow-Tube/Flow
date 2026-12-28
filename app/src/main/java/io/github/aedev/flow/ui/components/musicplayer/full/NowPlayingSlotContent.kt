package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.layout.navigation.LocalMediaNavigator
import io.github.aedev.flow.ui.components.musicplayer.queue.QueueActions
import io.github.aedev.flow.ui.components.musicplayer.queue.QueueList
import io.github.aedev.flow.ui.components.musicplayer.queue.QueuePullUpSheet
import io.github.aedev.flow.ui.components.musicplayer.queue.QueuePullUpState
import io.github.aedev.flow.ui.components.musicplayer.queue.QueueSheet
import io.github.aedev.flow.ui.components.musicplayer.queue.QueueSwipes
import io.github.aedev.flow.ui.components.shared.SkipDirection
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The artwork slot: the cover (or the music video under it), with the swipe-to-skip carousel. */
@Composable
internal fun NowPlayingArtwork(
    immersive: Boolean,
    isPlaying: Boolean,
    thumbnailUrl: String?,
    previousTrack: MusicTrack?,
    nextTrack: MusicTrack?,
    previewDirection: SkipDirection?,
    isLoading: Boolean,
    hideArtwork: Boolean,
    videoShowing: Boolean,
    videoPlayer: Player?,
    animatedArtwork: (@Composable () -> Unit)?,
    viewModel: MusicPlayerViewModel,
    onDragPreviewChange: (SkipDirection?) -> Unit,
    onVideoShowingChange: (Boolean) -> Unit,
    tapAction: CoverTapAction?,
    onTapAction: (CoverTapAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    // The cover fades out as the background turns Immersive, and back in as it leaves; only once it is
    // gone does the slot become the invisible gesture area Immersive keeps.
    val coverAlpha =
        animateFloatAsState(
            targetValue = if (immersive) 0f else 1f,
            animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
            label = "coverToImmersive",
        )
    val coverGone by remember { derivedStateOf { coverAlpha.value == 0f } }
    val slotHidden = immersive && coverGone
    PlayerArtworkFrame(
        immersive = slotHidden,
        isPlaying = isPlaying,
        modifier = modifier.graphicsLayer { alpha = if (slotHidden) 1f else coverAlpha.value },
    ) {
        PlayerArtwork(
            thumbnailUrl = thumbnailUrl,
            previousThumbnailUrl = previousTrack?.highResThumbnailUrl,
            nextThumbnailUrl = nextTrack?.highResThumbnailUrl,
            previewDirection = previewDirection,
            isLoading = isLoading,
            hideArtwork = hideArtwork || slotHidden || videoShowing,
            hiddenArtworkColor =
                if (slotHidden || videoShowing) Color.Unspecified else MaterialTheme.colorScheme.surfaceContainerHigh,
            onSkipPrevious = { viewModel.skipToPrevious() },
            onSkipNext = { viewModel.skipToNext() },
            modifier = Modifier.fillMaxSize(),
            onDragPreviewChange = onDragPreviewChange,
            onTap = tapAction?.let { action -> { onTapAction(action) } },
            onTapLabel = tapAction?.let { stringResource(it.label) },
            underlay =
                videoPlayer?.let { player ->
                    {
                        PlayerVideo(
                            player = player,
                            cornerRadius = PlayerArtworkCornerRadius,
                            onShowingChange = onVideoShowingChange,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                },
            overlay = animatedArtwork.takeUnless { immersive },
        )
    }
}

private val CoverTapAction.label: Int
    get() =
        when (this) {
            CoverTapAction.FULLSCREEN -> R.string.music_cover_fullscreen_open
            CoverTapAction.IMMERSIVE_ON -> R.string.music_cover_immersive_open
            CoverTapAction.IMMERSIVE_OFF -> R.string.music_cover_immersive_close
        }

/** Title and artist with like, download and save; a tap on the artist opens them, or a picker for several. */
@Composable
internal fun NowPlayingHeader(
    title: String,
    artist: String,
    track: MusicTrack?,
    uiState: MusicPlayerUiState,
    animateTrackText: Boolean,
    controlScheme: ColorScheme,
    viewModel: MusicPlayerViewModel,
    sheets: FullPlayerSheetState,
    artistScope: CoroutineScope,
    modifier: Modifier = Modifier,
    rowButtons: List<PlayerRowButton> = emptyList(),
    plainActions: Boolean = false,
    accentTitle: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val navigator = LocalMediaNavigator.current
    val deviceFile = LocalMediaIds.isLocal(uiState.currentTrack?.videoId)
    MaterialTheme(colorScheme = controlScheme) {
        PlayerTrackHeader(
            title = title,
            artist = artist,
            onArtistClick = {
                if (track != null) {
                    artistScope.launch {
                        val artists = viewModel.resolveArtists(track)
                        when {
                            artists.size > 1 -> sheets.artists = artists
                            artists.size == 1 -> navigator.openArtist(artists.first().id.orEmpty())
                        }
                    }
                }
            },
            animateTrackText = animateTrackText,
            isLiked = uiState.isLiked,
            isDownloaded = uiState.downloadedTrackIds.contains(uiState.currentTrack?.videoId),
            onLikeClick = { viewModel.toggleLike() },
            onDownloadClick = { viewModel.downloadTrack() },
            onAddToPlaylist = { if (!deviceFile) sheets.save = true },
            modifier = modifier,
            showLike = PlayerRowButton.LIKE !in rowButtons,
            showDownload = PlayerRowButton.DOWNLOAD !in rowButtons && !deviceFile,
            plainActions = plainActions,
            accentTitle = accentTitle,
            trailing = trailing,
            leading = leading,
        )
    }
}

/** The wide layout's side pane: Up next or the lyrics, which stop while the player is closed or the sheet covers them. */
@Composable
internal fun NowPlayingSidePane(
    tab: PlayerSidePaneTab,
    onTabChange: (PlayerSidePaneTab) -> Unit,
    onOpenFullLyrics: () -> Unit,
    lyricsBackdrop: Color,
    lyricsAccent: Color,
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    positionState: State<Long>,
    isPlayerSheetExpanded: Boolean,
    showLyricsSheet: Boolean,
    queueSwipes: QueueSwipes,
    queueActions: QueueActions,
    modifier: Modifier = Modifier,
) {
    PlayerSidePane(
        tab = tab,
        onTabChange = onTabChange,
        onOpenFullLyrics = onOpenFullLyrics,
        lyricsBackdrop = lyricsBackdrop,
        upNext = {
            QueueList(
                queue = uiState.queue,
                radioTracks = uiState.autoplaySuggestions,
                radioFilters = uiState.radioFilters,
                currentIndex = uiState.currentQueueIndex,
                // The warm tree stays composed while collapsed; the row waveform must not animate there.
                isPlaying = uiState.isPlaying && isPlayerSheetExpanded,
                isRadioLoading = uiState.isRadioLoading,
                endlessRadioEnabled = uiState.endlessRadioEnabled,
                downloadedTrackIds = uiState.downloadedTrackIds,
                swipes = queueSwipes,
                actions = queueActions,
                clearNavigationBar = false,
                selectEntry = true,
            )
        },
        lyrics = {
            NowPlayingLyricsPane(
                uiState = uiState,
                viewModel = viewModel,
                accentColor = lyricsAccent,
                backdropColor = lyricsBackdrop,
                positionState = positionState,
                active = isPlayerSheetExpanded && !showLyricsSheet,
            )
        },
        modifier = modifier,
    )
}

/** The queue pulled up over the phone layouts. */
@Composable
internal fun NowPlayingQueueSheet(
    state: QueuePullUpState,
    uiState: MusicPlayerUiState,
    queueSwipes: QueueSwipes,
    queueActions: QueueActions,
    modifier: Modifier = Modifier,
) {
    QueuePullUpSheet(state, modifier) { cornerRadius, dragHandleModifier ->
        QueueSheet(
            sheetCornerRadius = cornerRadius,
            queue = uiState.queue,
            radioTracks = uiState.autoplaySuggestions,
            radioFilters = uiState.radioFilters,
            currentIndex = uiState.currentQueueIndex,
            isPlaying = uiState.isPlaying,
            isRadioLoading = uiState.isRadioLoading,
            endlessRadioEnabled = uiState.endlessRadioEnabled,
            shuffleEnabled = uiState.shuffleEnabled,
            repeatMode = uiState.repeatMode,
            downloadedTrackIds = uiState.downloadedTrackIds,
            swipes = queueSwipes,
            actions = queueActions,
            dragHandleModifier = dragHandleModifier,
        )
    }
}
