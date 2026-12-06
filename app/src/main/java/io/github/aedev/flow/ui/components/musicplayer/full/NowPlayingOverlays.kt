package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.luminance
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.musicplayer.common.PlayerBackdropColors
import io.github.aedev.flow.ui.components.musicplayer.common.rememberMusicPlayerColorScheme
import io.github.aedev.flow.ui.components.musicplayer.lyrics.DEFAULT_LYRICS_TEXT_SIZE
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LARGE_LYRICS_TEXT_SIZE
import io.github.aedev.flow.ui.components.shared.MediaPalette
import io.github.aedev.flow.ui.components.shared.MediaSleepTimerSheet
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel

/** What opens over the full player: the lyrics sheet, the full-screen cover and the sleep timer. */
@Composable
internal fun NowPlayingOverlays(
    track: MusicTrack,
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    thumbnailUrl: String,
    palette: MediaPalette,
    backdrop: PlayerBackdropColors,
    controlScheme: ColorScheme,
    splitTransport: Boolean,
    positionState: State<Long>,
    layout: MusicPlayerLayout,
    expanded: Boolean,
    videoShowing: Boolean,
    sheets: FullPlayerSheetState,
    lyricsSheetShown: Boolean,
    onLyricsSheetDismiss: () -> Unit,
    coverFullscreen: Boolean,
    onCoverDismiss: () -> Unit,
    onOpenLyrics: () -> Unit,
) {
    val largeLyrics = layout == MusicPlayerLayout.WIDE || layout == MusicPlayerLayout.PORTRAIT_LARGE
    NowPlayingLyricsSheet(
        uiState = uiState,
        viewModel = viewModel,
        visible = lyricsSheetShown,
        retainContent = expanded,
        backdropBaseColor = palette.base,
        accentColor = MaterialTheme.colorScheme.primary,
        fallbackTitle = track.title,
        fallbackArtist = track.artist,
        artworkUrl = thumbnailUrl,
        positionState = positionState,
        baseTextSize = if (largeLyrics) LARGE_LYRICS_TEXT_SIZE else DEFAULT_LYRICS_TEXT_SIZE,
        onDismiss = onLyricsSheetDismiss,
    )

    if (coverFullscreen) {
        // The full-screen cover always draws on the dark blurred ground, so a light player lends it the
        // cover's dark scheme; otherwise its line, arrow and times would be dark on dark.
        val darkScheme = rememberMusicPlayerColorScheme(palette, MusicPlayerBackgroundStyle.BLUR)
        val lightPlayer = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        MaterialTheme(colorScheme = if (lightPlayer) darkScheme else MaterialTheme.colorScheme) {
            FullscreenCover(
                thumbnailUrl = thumbnailUrl,
                backdrop = backdrop,
                controlScheme = if (lightPlayer) darkScheme else controlScheme,
                splitTransport = splitTransport,
                uiState = uiState,
                viewModel = viewModel,
                positionState = positionState,
                expanded = expanded,
                videoShowing = videoShowing,
                onDismiss = onCoverDismiss,
                onOpenLyrics = onOpenLyrics,
            )
        }
    }

    // Hosted here rather than at app level so it picks up the palette-derived scheme.
    if (sheets.sleepTimer) {
        MediaSleepTimerSheet(onDismiss = { sheets.sleepTimer = false })
    }
}
