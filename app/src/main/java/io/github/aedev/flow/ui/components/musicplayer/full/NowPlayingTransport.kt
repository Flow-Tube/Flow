package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.player.RepeatMode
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
    StyledTransport(
        style = style,
        split = split,
        plainPlay = plainPlay,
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
        onPreviewDirectionChange = onPreviewDirectionChange,
    )
}

/**
 * The transport in the music player's button [style], for any host that can play, skip, shuffle and repeat: the
 * full player and the lock screen draw the same buttons (#2439).
 */
@Composable
internal fun StyledTransport(
    style: MusicButtonStyle,
    split: Boolean,
    plainPlay: Boolean,
    isPlaying: Boolean,
    isBuffering: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onShuffleClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseToggle: () -> Unit,
    onNextClick: () -> Unit,
    onRepeatClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPreviewDirectionChange: (SkipDirection?) -> Unit = {},
) {
    when (style) {
        MusicButtonStyle.MODERN -> {
            MediaPlaybackControls(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                onPreviousClick = onPreviousClick,
                onPlayPauseToggle = onPlayPauseToggle,
                onNextClick = onNextClick,
                modifier = modifier,
                onPreviewDirectionChange = onPreviewDirectionChange,
                split = split,
            )
        }

        MusicButtonStyle.CLASSIC -> {
            ClassicTransport(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                shuffleEnabled = shuffleEnabled,
                repeatMode = repeatMode,
                onShuffleClick = onShuffleClick,
                onPreviousClick = onPreviousClick,
                onPlayPauseToggle = onPlayPauseToggle,
                onNextClick = onNextClick,
                onRepeatClick = onRepeatClick,
                modifier = modifier,
                plainPlay = plainPlay,
            )
        }

        MusicButtonStyle.VINTAGE -> {
            VintageTransport(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                onPreviousClick = onPreviousClick,
                onPlayPauseToggle = onPlayPauseToggle,
                onNextClick = onNextClick,
                modifier = modifier,
            )
        }
    }
}
