package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.data.local.PlayerRowButton
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.music.sheet.AnimatedArtworkRow
import io.github.aedev.flow.ui.components.music.sheet.CrossfadePauseRow
import io.github.aedev.flow.ui.components.music.sheet.MusicArtistsSheet
import io.github.aedev.flow.ui.components.music.sheet.MusicQuickActionsSheet
import io.github.aedev.flow.ui.components.music.sheet.SaveSongSheet
import io.github.aedev.flow.ui.components.music.sheet.SaveSongsSheet
import io.github.aedev.flow.ui.components.musicplayer.sheet.AudioSettingsSheet
import io.github.aedev.flow.ui.screens.music.AnimatedArtworkViewModel
import io.github.aedev.flow.ui.screens.music.CrossfadePauseViewModel
import io.github.aedev.flow.ui.screens.music.MusicCastViewModel

/** Which of the full player's own sheets is open. */
@Stable
internal class FullPlayerSheetState {
    var moreOptions by mutableStateOf(false)
    var save by mutableStateOf(false)
    var saveTracks by mutableStateOf(emptyList<MusicTrack>())
    var audioSettings by mutableStateOf(false)
    var sleepTimer by mutableStateOf(false)
    var artists by mutableStateOf(emptyList<MusicArtist>())
    var castPicker by mutableStateOf(false)

    /** The song the sheet was opened for, which it stays on when the next one starts. */
    var animatedArtwork by mutableStateOf<MusicTrack?>(null)

    /** Opens what an action row button that isn't a toggle stands for. */
    fun open(button: PlayerRowButton) {
        when (button) {
            PlayerRowButton.SLEEP_TIMER -> sleepTimer = true

            PlayerRowButton.ADD_TO_PLAYLIST -> save = true

            PlayerRowButton.AUDIO_EFFECTS -> audioSettings = true

            PlayerRowButton.CAST -> castPicker = true

            PlayerRowButton.LYRICS,
            PlayerRowButton.SHUFFLE,
            PlayerRowButton.REPEAT,
            PlayerRowButton.QUEUE,
            PlayerRowButton.LIKE,
            PlayerRowButton.DOWNLOAD,
            PlayerRowButton.ANIMATED_ARTWORK,
            -> Unit
        }
    }
}

@Composable
internal fun FullPlayerSheets(
    state: FullPlayerSheetState,
    currentTrack: MusicTrack?,
    isPlayerSheetExpanded: Boolean,
    artworkViewModel: AnimatedArtworkViewModel,
) {
    if (state.save && currentTrack != null) {
        SaveSongSheet(
            track = currentTrack,
            onDismiss = { state.save = false },
        )
    }

    if (state.saveTracks.isNotEmpty()) {
        SaveSongsSheet(
            tracks = state.saveTracks,
            onDismiss = { state.saveTracks = emptyList() },
        )
    }

    if (state.moreOptions && currentTrack != null) {
        val crossfade: CrossfadePauseViewModel = hiltViewModel()
        val crossfadeOn by crossfade.crossfadeOn.collectAsStateWithLifecycle()
        val crossfadePaused by crossfade.paused.collectAsStateWithLifecycle()
        val cast: MusicCastViewModel = hiltViewModel()
        val artworkOn by artworkViewModel.isEnabled.collectAsStateWithLifecycle()
        val artworkChoice by remember(currentTrack.videoId) { artworkViewModel.choiceFor(currentTrack.videoId) }
            .collectAsStateWithLifecycle(null)
        MusicQuickActionsSheet(
            track = currentTrack,
            onDismiss = { state.moreOptions = false },
            onAudioEffectsClick = { state.audioSettings = true },
            onSleepTimerClick = { state.sleepTimer = true },
            crossfadePause = if (crossfadeOn) CrossfadePauseRow(crossfadePaused, crossfade::toggle) else null,
            onCastClick = cast::openPicker,
            animatedArtwork =
                if (artworkOn) AnimatedArtworkRow(artworkChoiceLabel(artworkChoice)) { state.animatedArtwork = currentTrack } else null,
        )
    }

    state.animatedArtwork?.let { track ->
        AnimatedArtworkSheet(
            track = track,
            viewModel = artworkViewModel,
            onDismiss = { state.animatedArtwork = null },
        )
    }

    if (state.castPicker) {
        val cast: MusicCastViewModel = hiltViewModel()
        LaunchedEffect(Unit) {
            cast.openPicker()
            state.castPicker = false
        }
    }

    currentTrack?.let { MusicCastHost(title = it.title) }

    if (state.audioSettings) {
        AudioSettingsSheet(
            onDismiss = { state.audioSettings = false },
        )
    }

    // The player stays composed under the mini bar, so the artists sheet closes with it.
    LaunchedEffect(isPlayerSheetExpanded) {
        if (!isPlayerSheetExpanded) state.artists = emptyList()
    }
    if (state.artists.isNotEmpty() && isPlayerSheetExpanded) {
        MusicArtistsSheet(
            artists = state.artists,
            onDismiss = { state.artists = emptyList() },
        )
    }
}
