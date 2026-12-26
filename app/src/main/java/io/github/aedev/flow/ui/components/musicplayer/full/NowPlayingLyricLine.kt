package io.github.aedev.flow.ui.components.musicplayer.full

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.ui.components.musicplayer.lyrics.PlayerLyricLine
import io.github.aedev.flow.ui.components.musicplayer.lyrics.PlayerLyricLineMinHeight
import io.github.aedev.flow.ui.components.musicplayer.lyrics.SyncedLines
import io.github.aedev.flow.ui.components.musicplayer.lyrics.playerLyricLineEntries
import io.github.aedev.flow.ui.screens.music.MusicPlayerViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

/** The gap between the lyric line and the title under it, as on the lock screen. */
private val LyricLineGap = 12.dp

/** The room the cover gives up for the line: enough for a line that wraps once, so the title never moves. */
internal val PlayerLyricLineSpace = LyricLineGap + PlayerLyricLineMinHeight

/** The height the line takes from the cover when the layout has room for it. */
internal fun lyricLineSpace(hasRoom: Boolean): Dp = if (hasRoom) PlayerLyricLineSpace else 0.dp

/** The phone column and a phone turned sideways have room for the line above the title; wide windows show the lyrics pane. */
internal fun lyricLineHasRoom(
    enabled: Boolean,
    layout: MusicPlayerLayout,
): Boolean = enabled && layout != MusicPlayerLayout.WIDE

/** The line follows the song only while someone can see it: not collapsed, not under the lyrics, the queue or a video. */
internal fun lyricLineActive(
    expanded: Boolean,
    lyricsShown: Boolean,
    queueCovers: Boolean,
    videoShowing: Boolean,
): Boolean = expanded && !lyricsShown && !queueCovers && !videoShowing

/** The current song's synced lines as the lyric line shows them, or null when it has none. */
internal fun lyricLineLines(
    syncedLyrics: List<LyricsEntry>,
    offsetMs: Long,
): SyncedLines? =
    playerLyricLineEntries(syncedLyrics)
        .takeIf { lines ->
            lines.any { it.text.isNotBlank() }
        }?.let { SyncedLines(it, offsetMs) }

/** The line's slot above the header, under the cover as Metrolist shows it, or null when the layout keeps no room for it. */
internal fun nowPlayingLyricLineSlot(
    hasRoom: Boolean,
    viewModel: MusicPlayerViewModel,
    isPlaying: Boolean,
    positionState: State<Long>,
    active: Boolean,
    showLine: Boolean,
    color: Color,
    onClick: () -> Unit,
): (@Composable (Modifier) -> Unit)? =
    if (hasRoom) {
        { modifier -> NowPlayingLyricLine(viewModel, isPlaying, positionState, active, showLine, color, onClick, modifier) }
    } else {
        null
    }

/**
 * The player's lyric line above the title, as on the lock screen. It reads the lyrics the player already
 * holds and never looks any up. While no line is sung its room closes and the cover re-centres in it, as
 * Metrolist does; the title and the controls under it never move.
 */
@Composable
internal fun NowPlayingLyricLine(
    viewModel: MusicPlayerViewModel,
    isPlaying: Boolean,
    positionState: State<Long>,
    active: Boolean,
    showLine: Boolean,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lines by rememberLyricLineLines(viewModel)
    val positionKey by rememberLyricLinePositionKey(positionState)
    val shown = lines?.takeIf { showLine }
    var sung by remember { mutableStateOf(false) }
    val open by animateFloatAsState(
        targetValue = if (shown != null && sung) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "lyricLineRoom",
    )
    // One line tall, so a single line sits right above the title; a wrapped line grows into the room the cover gave up.
    val oneLine =
        with(LocalDensity.current) {
            MaterialTheme.typography.titleMedium.lineHeight
                .toDp()
        }
    Box(
        modifier =
            modifier
                .layout { measurable, constraints ->
                    // Read while measuring, so opening and closing the room never recomposes.
                    val placeable = measurable.measure(constraints)
                    val height = (placeable.height * open).roundToInt().coerceAtLeast(0)
                    layout(placeable.width, height) { placeable.place(0, height - placeable.height) }
                }.padding(bottom = LyricLineGap)
                .fillMaxWidth()
                .heightIn(min = oneLine)
                .clickable(
                    enabled = shown != null,
                    interactionSource = null,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.lyrics),
                    onClick = onClick,
                ),
    ) {
        if (shown != null) {
            PlayerLyricLine(
                lyrics = shown,
                isPlaying = isPlaying,
                positionKey = positionKey,
                active = active,
                color = color,
                minHeight = oneLine,
                onSungChange = { sung = it },
            )
        }
    }
}

/** The current song's synced lines from the player, filtered again only when the lyrics or the offset change. */
@Composable
internal fun rememberLyricLineLines(viewModel: MusicPlayerViewModel): State<SyncedLines?> {
    val linesFlow =
        remember(viewModel) {
            viewModel.uiState
                .map { it.syncedLyrics to it.lyricsSyncOffsetMs }
                .distinctUntilChanged()
                .map { (synced, offsetMs) -> lyricLineLines(synced, offsetMs) }
        }
    return linesFlow.collectAsStateWithLifecycle(initialValue = null)
}

/** The player's once-a-second position as the lyric line's [PlayerLyricLine] key, changing only when the second does. */
@Composable
internal fun rememberLyricLinePositionKey(positionState: State<Long>): State<Long> =
    remember(positionState) { derivedStateOf { positionState.value / POSITION_KEY_MS } }

private const val POSITION_KEY_MS = 1_000L
