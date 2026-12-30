package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import io.github.aedev.flow.data.local.LyricsColour
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.ui.components.musicplayer.common.ImmersiveArt
import io.github.aedev.flow.ui.components.musicplayer.common.lyricsAccentColor
import io.github.aedev.flow.ui.components.musicplayer.common.playerBackdropColors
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
    animatedArtwork: (@Composable () -> Unit)?,
    immersiveArt: ImmersiveArt,
    controlScheme: ColorScheme,
    lyricLine: Boolean,
    lyricsColour: LyricsColour,
    accentTitle: Boolean,
    lyricsAccent: Color,
    positionState: State<Long>,
    layout: MusicPlayerLayout,
    expanded: Boolean,
    videoShowing: Boolean,
    sheets: FullPlayerSheetState,
    lyricsSheetShown: Boolean,
    onLyricsSheetDismiss: () -> Unit,
    cover: CoverTransition,
    coverOverPlayerArt: Boolean,
    onCoverDismiss: () -> Unit,
    onOpenLyrics: () -> Unit,
) {
    val largeLyrics = layout == MusicPlayerLayout.WIDE || layout == MusicPlayerLayout.PORTRAIT_LARGE
    if (cover.composed) {
        // The full-screen cover always draws on the dark Immersive ground, so a light player lends it the
        // cover's dark colours; otherwise its line, song and times would be dark on dark.
        val darkScheme = rememberMusicPlayerColorScheme(palette, MusicPlayerBackgroundStyle.IMMERSIVE)
        val darkBackdrop = remember(palette) { playerBackdropColors(palette.base, palette.accent, light = false) }
        val lightPlayer = MaterialTheme.colorScheme.surface.luminance() > 0.5f
        val coverControls = if (lightPlayer) darkScheme else controlScheme
        MaterialTheme(colorScheme = if (lightPlayer) darkScheme else MaterialTheme.colorScheme) {
            FullscreenCover(
                cover = cover,
                ownBackground = !coverOverPlayerArt,
                artworkAtStart = layout == MusicPlayerLayout.WIDE || layout == MusicPlayerLayout.SPLIT,
                thumbnailUrl = thumbnailUrl,
                backdrop = darkBackdrop,
                animatedArtwork = animatedArtwork,
                immersiveArt = immersiveArt,
                controlScheme = coverControls,
                lyricLine = lyricLine,
                lyricLineColor = lyricsAccentColor(lyricsColour, MaterialTheme.colorScheme, coverControls),
                titleColor = if (accentTitle) coverControls.primary else MaterialTheme.colorScheme.onSurface,
                uiState = uiState,
                viewModel = viewModel,
                positionState = positionState,
                expanded = expanded,
                videoShowing = videoShowing,
                onDismiss = onCoverDismiss,
                onOpenLyrics = onOpenLyrics,
                underSheet = lyricsSheetShown,
            )
        }
    }

    // After the full-screen cover, so a lyric line tap there opens the sheet on top of it.
    NowPlayingLyricsSheet(
        uiState = uiState,
        viewModel = viewModel,
        visible = lyricsSheetShown,
        retainContent = expanded,
        backdropBaseColor = palette.base,
        accentColor = lyricsAccent,
        fallbackTitle = track.title,
        fallbackArtist = track.artist,
        artworkUrl = thumbnailUrl,
        positionState = positionState,
        baseTextSize = if (largeLyrics) LARGE_LYRICS_TEXT_SIZE else DEFAULT_LYRICS_TEXT_SIZE,
        onDismiss = onLyricsSheetDismiss,
    )

    // Hosted here rather than at app level so it picks up the palette-derived scheme.
    if (sheets.sleepTimer) {
        MediaSleepTimerSheet(onDismiss = { sheets.sleepTimer = false })
    }
}
