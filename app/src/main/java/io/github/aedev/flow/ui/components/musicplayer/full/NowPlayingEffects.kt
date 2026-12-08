package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import io.github.aedev.flow.ui.screens.music.MusicVideoSwitchViewModel

/**
 * What the full player does as the song changes and the sheet opens: fetch the song's related list, warm
 * its lyrics, tell the view model whether the player is open and hold the precise progress tick while it is.
 */
@Composable
internal fun NowPlayingEffects(
    track: MusicTrack,
    expanded: Boolean,
    viewModel: MusicPlayerViewModel,
    videoSwitch: MusicVideoSwitchViewModel,
) {
    LaunchedEffect(track.videoId) {
        // A song swapped for its video keeps the song's related list rather than fetching another.
        viewModel.fetchRelatedContent(videoSwitch.listenId(track.videoId))
        // [track] comes from the manager a frame late, so a different song here only means a newer one was chosen.
        if (EnhancedMusicPlayerManager.currentTrack.value?.videoId == track.videoId) viewModel.warmLyrics(track)
    }

    DisposableEffect(expanded) {
        viewModel.setPlayerOpen(expanded)
        onDispose { viewModel.setPlayerOpen(false) }
    }

    if (expanded) {
        DisposableEffect(Unit) {
            EnhancedMusicPlayerManager.acquirePreciseProgress()
            onDispose { EnhancedMusicPlayerManager.releasePreciseProgress() }
        }
    }
}
