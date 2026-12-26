package io.github.aedev.flow.ui.screens.lockscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import coil3.compose.AsyncImage
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MusicButtonStyle
import io.github.aedev.flow.data.local.MusicPlayerBackgroundStyle
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.player.RepeatMode
import io.github.aedev.flow.ui.components.musicplayer.common.MusicTransport
import io.github.aedev.flow.ui.components.musicplayer.common.PreciseProgressWhileStarted
import io.github.aedev.flow.ui.components.musicplayer.common.lyricsAccentColor
import io.github.aedev.flow.ui.components.musicplayer.common.rememberMusicPlayerAppearance
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerProgressSlider
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerSegmentInnerShape
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerSegmentLeadingShape
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerSegmentTrailingShape
import io.github.aedev.flow.ui.components.musicplayer.controls.PlayerToggleButton
import io.github.aedev.flow.ui.components.musicplayer.full.PlayerArtworkCornerRadius
import io.github.aedev.flow.ui.components.musicplayer.full.PlayerArtworkFrame
import io.github.aedev.flow.ui.components.musicplayer.full.PlayerBackground
import io.github.aedev.flow.ui.components.musicplayer.full.StyledTransport
import io.github.aedev.flow.ui.components.musicplayer.lyrics.PlayerLyricLine
import io.github.aedev.flow.ui.components.musicplayer.lyrics.SyncedLines

private val UnlockDistance = 96.dp
private val ActionGroupHeight = 42.dp
private val ActionGroupSpacing = 4.dp
private val CoverSpacing = 24.dp

/**
 * The current song over the lock screen, drawn with the music player's own background style and colours
 * (#2208): immersive fills the top with the cover, any other style shows the cover as a card unless the
 * user hides artwork. Below sit the word-synced lyric line above the title, the seek bar in the user's
 * chosen style, the controls and a like / shuffle / repeat group. Everything else stays behind the lock.
 */
@Composable
internal fun LockScreenPlayerScreen(
    onUnlock: () -> Unit,
    lyricsViewModel: LockScreenLyricsViewModel = hiltViewModel(),
) {
    val track by EnhancedMusicPlayerManager.currentTrack.collectAsStateWithLifecycle()
    val state by EnhancedMusicPlayerManager.playerState.collectAsStateWithLifecycle()
    val position by EnhancedMusicPlayerManager.currentPosition.collectAsStateWithLifecycle()
    val lyrics by lyricsViewModel.lyrics.collectAsStateWithLifecycle()
    val song = track ?: return
    PreciseProgressWhileStarted()

    val appearance = rememberMusicPlayerAppearance(song.highResThumbnailUrl)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val showCover = appearance.backgroundStyle != MusicPlayerBackgroundStyle.IMMERSIVE && !appearance.hideArtwork
    val unlockPx = with(LocalDensity.current) { UnlockDistance.toPx() }
    var dragged by remember { mutableFloatStateOf(0f) }
    MaterialTheme(colorScheme = appearance.playerScheme) {
        Box(modifier = Modifier.fillMaxSize()) {
            PlayerBackground(
                thumbnailUrl = song.highResThumbnailUrl,
                style = appearance.backgroundStyle,
                backdrop = appearance.backdrop,
                trackId = song.videoId,
                motionRunning = state.isPlaying && lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
                immersiveArt = appearance.immersiveArt,
            )
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .draggable(
                            state = rememberDraggableState { delta -> dragged += delta },
                            orientation = Orientation.Vertical,
                            onDragStarted = { dragged = 0f },
                            onDragStopped = { if (dragged < -unlockPx) onUnlock() },
                        ).safeDrawingPadding()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
            ) {
                if (showCover) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = CoverSpacing),
                        contentAlignment = Alignment.Center,
                    ) {
                        LockScreenCover(song.highResThumbnailUrl, state.isPlaying, Modifier.aspectRatio(1f))
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                lyrics?.takeIf { it.videoId == song.videoId && it.lines.isNotEmpty() }?.let { shown ->
                    PlayerLyricLine(
                        lyrics = remember(shown) { SyncedLines(shown.lines, shown.offsetMs) },
                        isPlaying = state.isPlaying,
                        positionKey = state.position / POSITION_KEY_MS,
                        color = lyricsAccentColor(appearance.lyricsColour, appearance.playerScheme, appearance.controlScheme),
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                TrackText(song, if (appearance.accentTitle) appearance.controlScheme.primary else MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                MaterialTheme(colorScheme = appearance.controlScheme) {
                    PlayerProgressSlider(
                        positionProvider = { position },
                        duration = state.duration,
                        onSeekTo = EnhancedMusicPlayerManager::seekTo,
                        onSeekStart = EnhancedMusicPlayerManager::armSeek,
                        isPlaying = state.isPlaying,
                    )
                    Spacer(Modifier.height(8.dp))
                    LockScreenTransport(appearance.buttonStyle, appearance.transport, state.isPlaying, state.isBuffering)
                    Spacer(Modifier.height(16.dp))
                    LockScreenActions(appearance.buttonStyle)
                }
                Spacer(Modifier.height(16.dp))
                UnlockHint(onUnlock, Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

/** The still cover in the music player's frame; animated artwork stays off over the lock screen. */
@Composable
private fun LockScreenCover(
    thumbnailUrl: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    PlayerArtworkFrame(immersive = false, isPlaying = isPlaying, modifier = modifier) {
        AsyncImage(
            model = thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(PlayerArtworkCornerRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
    }
}

@Composable
private fun TrackText(
    song: MusicTrack,
    titleColor: Color,
) {
    Text(
        text = song.title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = titleColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        text = song.artist,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** The music player's transport in its button [style], so the lock screen matches the player (#2439). */
@Composable
private fun LockScreenTransport(
    style: MusicButtonStyle,
    transport: MusicTransport,
    isPlaying: Boolean,
    isBuffering: Boolean,
) {
    val shuffle by EnhancedMusicPlayerManager.shuffleEnabled.collectAsStateWithLifecycle()
    val repeat by EnhancedMusicPlayerManager.repeatMode.collectAsStateWithLifecycle()
    StyledTransport(
        style = style,
        split = transport.split,
        plainPlay = transport.plainPlay,
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        shuffleEnabled = shuffle,
        repeatMode = repeat,
        onShuffleClick = EnhancedMusicPlayerManager::toggleShuffle,
        onPreviousClick = EnhancedMusicPlayerManager::playPrevious,
        onPlayPauseToggle = EnhancedMusicPlayerManager::togglePlayPause,
        onNextClick = EnhancedMusicPlayerManager::playNext,
        onRepeatClick = EnhancedMusicPlayerManager::toggleRepeat,
    )
}

/**
 * Like, shuffle and repeat under the transport: Modern's connected group, or plain icons as the Classic and
 * Vintage action rows draw them. Classic's transport already holds shuffle and repeat, so only Like is left.
 */
@Composable
private fun LockScreenActions(style: MusicButtonStyle) {
    when (style) {
        MusicButtonStyle.MODERN -> LockScreenActionGroup()
        MusicButtonStyle.CLASSIC -> LockScreenPlainActions(shuffleAndRepeat = false)
        MusicButtonStyle.VINTAGE -> LockScreenPlainActions(shuffleAndRepeat = true)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LockScreenPlainActions(shuffleAndRepeat: Boolean) {
    val liked by EnhancedMusicPlayerManager.isLiked.collectAsStateWithLifecycle()
    val shuffle by EnhancedMusicPlayerManager.shuffleEnabled.collectAsStateWithLifecycle()
    val repeat by EnhancedMusicPlayerManager.repeatMode.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier.fillMaxWidth().height(ActionGroupHeight),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlainAction(
            checked = liked,
            icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(if (liked) R.string.unlike else R.string.like),
            onClick = EnhancedMusicPlayerManager::emitToggleLikeEvent,
        )
        if (shuffleAndRepeat) {
            PlainAction(
                checked = shuffle,
                icon = Icons.Rounded.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                onClick = EnhancedMusicPlayerManager::toggleShuffle,
            )
            PlainAction(
                checked = repeat != RepeatMode.OFF,
                icon = if (repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = stringResource(R.string.repeat),
                onClick = EnhancedMusicPlayerManager::toggleRepeat,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlainAction(
    checked: Boolean,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.iconButtonColors(contentColor = if (checked) scheme.primary else scheme.onSurface),
        modifier = Modifier.semantics { selected = checked },
    ) {
        Icon(icon, contentDescription = contentDescription)
    }
}

/** Like, shuffle and repeat as one group, in the music player's action row style. */
@Composable
private fun LockScreenActionGroup() {
    val liked by EnhancedMusicPlayerManager.isLiked.collectAsStateWithLifecycle()
    val shuffle by EnhancedMusicPlayerManager.shuffleEnabled.collectAsStateWithLifecycle()
    val repeat by EnhancedMusicPlayerManager.repeatMode.collectAsStateWithLifecycle()
    Row(
        modifier = Modifier.fillMaxWidth().height(ActionGroupHeight),
        horizontalArrangement = Arrangement.spacedBy(ActionGroupSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerToggleButton(
            checked = liked,
            checkedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = stringResource(if (liked) R.string.unlike else R.string.like),
            uncheckedShape = PlayerSegmentLeadingShape,
            onClick = EnhancedMusicPlayerManager::emitToggleLikeEvent,
        )
        PlayerToggleButton(
            checked = shuffle,
            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            icon = Icons.Rounded.Shuffle,
            contentDescription = stringResource(R.string.shuffle),
            uncheckedShape = PlayerSegmentInnerShape,
            onClick = EnhancedMusicPlayerManager::toggleShuffle,
        )
        PlayerToggleButton(
            checked = repeat != RepeatMode.OFF,
            checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            icon = if (repeat == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            contentDescription = stringResource(R.string.repeat),
            uncheckedShape = PlayerSegmentTrailingShape,
            onClick = EnhancedMusicPlayerManager::toggleRepeat,
        )
    }
}

@Composable
private fun UnlockHint(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clip(MaterialTheme.shapes.medium)
                .clickable(role = Role.Button, onClick = onUnlock)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = stringResource(R.string.lock_screen_player_unlock),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The player's coarse position ticks once a second; a new second re-reads the lyric line, so a seek shows soon. */
private const val POSITION_KEY_MS = 1_000L
