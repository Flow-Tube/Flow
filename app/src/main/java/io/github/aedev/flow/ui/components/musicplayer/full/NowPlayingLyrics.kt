package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.ui.components.musicplayer.lyrics.InlineLyricsPanel
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsDisplayOptions
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsMenuHost
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsMenuModel
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsMenuState
import io.github.aedev.flow.ui.components.musicplayer.lyrics.LyricsSyncOffsetRow
import io.github.aedev.flow.ui.components.musicplayer.lyrics.MusicLyricsSheet
import io.github.aedev.flow.ui.components.musicplayer.lyrics.PANE_LYRICS_TEXT_SIZE
import io.github.aedev.flow.ui.components.musicplayer.lyrics.lyricsTextAlignFor
import io.github.aedev.flow.ui.screens.music.MusicPlayerUiState
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel

/** The player's lyrics wired to its state: the full-screen sheet every layout can open. */
@Composable
internal fun NowPlayingLyricsSheet(
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    visible: Boolean,
    retainContent: Boolean,
    backdropBaseColor: Color,
    accentColor: Color,
    fallbackTitle: String,
    fallbackArtist: String,
    artworkUrl: String,
    positionState: State<Long>,
    baseTextSize: Float,
    onDismiss: () -> Unit,
) {
    MusicLyricsSheet(
        visible = visible,
        retainContent = retainContent,
        backdropBaseColor = backdropBaseColor,
        accentColor = accentColor,
        menu =
            rememberLyricsMenuModel(
                uiState = uiState,
                viewModel = viewModel,
                trackTitle = uiState.currentTrack?.title ?: fallbackTitle,
                trackArtist = uiState.currentTrack?.artist ?: fallbackArtist,
                artworkUrl = artworkUrl,
                positionState = positionState,
            ),
        isPlaying = uiState.isPlaying,
        isBuffering = uiState.isBuffering,
        isLoading = uiState.isLyricsLoading,
        baseTextSize = baseTextSize,
        onSeekTo = { viewModel.seekTo((it - uiState.lyricsSyncOffsetMs).coerceAtLeast(0L)) },
        onTogglePlayPause = { viewModel.togglePlayPause() },
        onDismiss = onDismiss,
    )
}

/**
 * The menu's view of the player's lyrics. Remembered on what the menu shows, so a surface that takes
 * it recomposes when the lyrics change and not on every player state update.
 */
@Composable
internal fun rememberLyricsMenuModel(
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    trackTitle: String,
    trackArtist: String,
    artworkUrl: String,
    positionState: State<Long>,
): LyricsMenuModel {
    val display = uiState.lyricsDisplay()
    val isLocal = LocalMediaIds.isLocal(uiState.currentTrack?.videoId)
    return remember(
        trackTitle,
        trackArtist,
        artworkUrl,
        uiState.lyrics,
        uiState.syncedLyrics,
        uiState.lyricsProviderName,
        uiState.lyricsTextAlign,
        uiState.lyricsSyncOffsetMs,
        display,
        uiState.lyricsCandidates,
        uiState.isBrowsingLyrics,
        isLocal,
        viewModel,
        positionState,
    ) {
        LyricsMenuModel(
            trackTitle = trackTitle,
            trackArtist = trackArtist,
            artworkUrl = artworkUrl,
            lyrics = uiState.lyrics,
            syncedLyrics = uiState.syncedLyrics,
            // Raw position — the panel's own sync loops apply syncOffsetMs; baking the
            // offset in here double-counted (and the loops ignored it anyway, #offset fix).
            positionProvider = { positionState.value },
            providerName = uiState.lyricsProviderName,
            alignPref = uiState.lyricsTextAlign,
            syncOffsetMs = uiState.lyricsSyncOffsetMs,
            display = display,
            candidates = uiState.lyricsCandidates,
            isBrowsing = uiState.isBrowsingLyrics,
            onRefresh = { viewModel.refreshLyrics() },
            onAlignChange = { viewModel.setLyricsTextAlign(it) },
            onDisplayChange = { viewModel.applyLyricsDisplay(display, it) },
            onAdjustOffset = { viewModel.adjustLyricsSyncOffset(it) },
            onResetOffset = { viewModel.resetLyricsSyncOffset() },
            onBrowseSources = { viewModel.browseLyricsCandidates() }.takeUnless { isLocal },
            onSearchSources = { title, artist -> viewModel.searchLyricsCandidates(title, artist) },
            onCancelBrowse = { viewModel.cancelLyricsBrowse() },
            onSelectCandidate = { viewModel.applyLyricsCandidate(it) },
            onApplyEditedLyrics = { viewModel.applyEditedLyrics(it) },
        )
    }
}

/**
 * The lyrics in the wide player's side pane. [active] is false whenever nobody can see the pane
 * (player collapsed, or the full-screen sheet over it) so its sync loop and spinner stop.
 */
@Composable
internal fun NowPlayingLyricsPane(
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    accentColor: Color,
    backdropColor: Color,
    positionState: State<Long>,
    active: Boolean,
) {
    InlineLyricsPanel(
        lyrics = uiState.lyrics,
        syncedLyrics = uiState.syncedLyrics,
        positionProvider = { positionState.value },
        isLoading = uiState.isLyricsLoading && active,
        accentColor = accentColor,
        onSeekTo = { viewModel.seekTo((it - uiState.lyricsSyncOffsetMs).coerceAtLeast(0L)) },
        providerName = uiState.lyricsProviderName,
        textAlign = lyricsTextAlignFor(uiState.lyricsTextAlign),
        syncOffsetMs = uiState.lyricsSyncOffsetMs,
        active = active,
        isPlaying = uiState.isPlaying,
        backdropColor = backdropColor,
        baseTextSize = PANE_LYRICS_TEXT_SIZE,
        display = uiState.lyricsDisplay(),
        modifier = Modifier.fillMaxSize(),
    )
}

private fun MusicPlayerUiState.lyricsDisplay() =
    LyricsDisplayOptions(
        showTranslation = lyricsShowTranslation,
        showRomanization = lyricsShowRomanization,
        autoRomanize = lyricsAutoRomanize,
        romanizationOnly = lyricsRomanizationOnly,
        keepScreenOn = lyricsKeepScreenOn,
        blurOtherLines = lyricsBlurOtherLines,
        background = lyricsBackground,
        animationStyle = lyricsAnimationStyle,
        glow = lyricsGlow,
    )

private fun MusicPlayerViewModel.applyLyricsDisplay(
    old: LyricsDisplayOptions,
    new: LyricsDisplayOptions,
) {
    if (new.showTranslation != old.showTranslation) setLyricsShowTranslation(new.showTranslation)
    if (new.showRomanization != old.showRomanization) setLyricsShowRomanization(new.showRomanization)
    if (new.autoRomanize != old.autoRomanize) setLyricsAutoRomanize(new.autoRomanize)
    if (new.romanizationOnly != old.romanizationOnly) setLyricsRomanizationOnly(new.romanizationOnly)
    if (new.keepScreenOn != old.keepScreenOn) setLyricsKeepScreenOn(new.keepScreenOn)
    if (new.blurOtherLines != old.blurOtherLines) setLyricsBlurOtherLines(new.blurOtherLines)
    if (new.background != old.background) setLyricsBackground(new.background)
    if (new.animationStyle != old.animationStyle) setLyricsAnimationStyle(new.animationStyle)
    if (new.glow != old.glow) setLyricsGlow(new.glow)
}

/**
 * The lyrics in place of the cover on the phone layout. Their menu opens from the title row
 * ([menuState]) and offers the lyrics page. [active] is false whenever nobody can see them, so the
 * panel stops.
 */
@Composable
internal fun NowPlayingLyricsInPlace(
    uiState: MusicPlayerUiState,
    viewModel: MusicPlayerViewModel,
    accentColor: Color,
    backdropColor: Color,
    artworkUrl: String,
    positionState: State<Long>,
    active: Boolean,
    menuState: LyricsMenuState,
    onOpenLyricsPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appear = remember { Animatable(0f) }
    val appearSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(appear) { appear.animateTo(1f, appearSpec) }
    val menu =
        rememberLyricsMenuModel(
            uiState = uiState,
            viewModel = viewModel,
            trackTitle = uiState.currentTrack?.title.orEmpty(),
            trackArtist = uiState.currentTrack?.artist.orEmpty(),
            artworkUrl = artworkUrl,
            positionState = positionState,
        )
    Column(modifier = modifier.graphicsLayer { alpha = appear.value }) {
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            NowPlayingLyricsPane(
                uiState = uiState,
                viewModel = viewModel,
                accentColor = accentColor,
                backdropColor = backdropColor,
                positionState = positionState,
                active = active,
            )
        }
        AnimatedVisibility(
            visible = menuState.syncControlsOpen,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            LyricsSyncOffsetRow(
                offsetMs = menu.syncOffsetMs,
                onAdjust = menu.onAdjustOffset,
                onReset = menu.onResetOffset,
                onHide = { menuState.syncControlsOpen = false },
                modifier = Modifier.padding(horizontal = PlayerHorizontalPadding).padding(top = 8.dp),
            )
        }
    }
    LyricsMenuHost(state = menuState, menu = menu, onOpenLyricsPage = onOpenLyricsPage)
}
