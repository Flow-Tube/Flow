package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.ui.components.musicplayer.controls.ClassicTransport
import io.github.aedev.flow.ui.components.musicplayer.controls.VintageTransport
import io.github.aedev.flow.ui.components.shared.MediaPlaybackControls
import io.github.aedev.flow.ui.components.shared.SkipDirection
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel

/** The full player's transport in the user's [style]; Modern is the [split] or pill transport, Classic may have a [plainPlay] button. */
@Composable
internal fun NowPlayingTransport(
    style: MusicButtonStyle,
    split: Boolean,
    plainPlay: Boolean,
    uiState: MusicPlayerUiState,
    isBuffering: Boolean,
    viewModel: MusicPlayerViewModel,
    onPreviewDirectionChange: (SkipDirection?) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (style) {
        MusicButtonStyle.MODERN -> {
            MediaPlaybackControls(
                isPlaying = uiState.isPlaying,
                isBuffering = isBuffering,
                onPreviousClick = { viewModel.skipToPrevious() },
                onPlayPauseToggle = { viewModel.togglePlayPause() },
                onNextClick = { viewModel.skipToNext() },
                modifier = modifier,
                onPreviewDirectionChange = onPreviewDirectionChange,
                split = split,
            )
        }

        MusicButtonStyle.CLASSIC -> {
            ClassicTransport(
                isPlaying = uiState.isPlaying,
                isBuffering = isBuffering,
                shuffleEnabled = uiState.shuffleEnabled,
                repeatMode = uiState.repeatMode,
                onShuffleClick = { viewModel.toggleShuffle() },
                onPreviousClick = { viewModel.skipToPrevious() },
                onPlayPauseToggle = { viewModel.togglePlayPause() },
                onNextClick = { viewModel.skipToNext() },
                onRepeatClick = { viewModel.toggleRepeat() },
                modifier = modifier,
                plainPlay = plainPlay,
            )
        }

        MusicButtonStyle.VINTAGE -> {
            VintageTransport(
                isPlaying = uiState.isPlaying,
                isBuffering = isBuffering,
                onPreviousClick = { viewModel.skipToPrevious() },
                onPlayPauseToggle = { viewModel.togglePlayPause() },
                onNextClick = { viewModel.skipToNext() },
                modifier = modifier,
            )
        }
    }
}
