package io.github.aedev.flow.ui.components.musicplayer.full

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

/** The gap between the artist and the lyric line, as on the lock screen. */
private val LyricLineTopGap = 12.dp

/** The room the cover gives up for the line: enough for a line that wraps once, so the controls never move. */
internal val PlayerLyricLineSpace = LyricLineTopGap + PlayerLyricLineMinHeight

/** Only the phone column has room for the line under the title; wide windows show the lyrics pane. */
internal fun lyricLineHasRoom(
    enabled: Boolean,
    layout: MusicPlayerLayout,
): Boolean = enabled && (layout == MusicPlayerLayout.COMPACT || layout == MusicPlayerLayout.PORTRAIT_LARGE)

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
): SyncedLines? = playerLyricLineEntries(syncedLyrics).takeIf { it.isNotEmpty() }?.let { SyncedLines(it, offsetMs) }

/**
 * The lock screen's lyric line under the title. It reads the lyrics the player already holds and
 * never looks any up. The space stays while a song has no synced lyrics, so the controls never move.
 */
@Composable
internal fun NowPlayingLyricLine(
    viewModel: MusicPlayerViewModel,
    isPlaying: Boolean,
    positionState: State<Long>,
    active: Boolean,
    showLine: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val linesFlow =
        remember(viewModel) {
            viewModel.uiState
                .map { it.syncedLyrics to it.lyricsSyncOffsetMs }
                .distinctUntilChanged()
                .map { (synced, offsetMs) -> lyricLineLines(synced, offsetMs) }
        }
    val lines by linesFlow.collectAsStateWithLifecycle(initialValue = null)
    val positionKey by remember(positionState) { derivedStateOf { positionState.value / POSITION_KEY_MS } }
    val shown = lines?.takeIf { showLine }
    // One line tall, so a single line sits right above the seek bar; a wrapped line grows into the room the cover gave up.
    val oneLine =
        with(LocalDensity.current) {
            MaterialTheme.typography.titleLarge.lineHeight
                .toDp()
        }
    Box(
        modifier =
            modifier
                .padding(top = LyricLineTopGap)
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
                minHeight = oneLine,
            )
        }
    }
}

private const val POSITION_KEY_MS = 1_000L
