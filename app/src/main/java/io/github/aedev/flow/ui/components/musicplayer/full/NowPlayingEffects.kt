package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.ui.components.musicplayer.common.PreciseProgressWhileStarted
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel

/**
 * What the full player does as the song changes and the sheet opens: warm the song's lyrics, tell the view
 * model whether the player is open and hold the precise progress tick while it is.
 */
@Composable
internal fun NowPlayingEffects(
    track: MusicTrack,
    expanded: Boolean,
    viewModel: MusicPlayerViewModel,
) {
    LaunchedEffect(track.videoId) {
        // [track] comes from the manager a frame late, so a different song here only means a newer one was chosen.
        if (EnhancedMusicPlayerManager.currentTrack.value?.videoId == track.videoId) viewModel.warmLyrics(track)
    }

    DisposableEffect(expanded) {
        viewModel.setPlayerOpen(expanded)
        onDispose { viewModel.setPlayerOpen(false) }
    }

    if (expanded) PreciseProgressWhileStarted()
}
