package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.data.lyrics.LyricsUtils

/** Room for a line that wraps once, so a long line doesn't move the title or the controls. */
internal val PlayerLyricLineMinHeight = 48.dp

/**
 * The lines a single lyric line shows, in time order: credits and background vocals dropped, and blank
 * markers kept only where a break is long enough to clear the line, so lyrics timed by line alone clear too.
 */
internal fun playerLyricLineEntries(entries: List<LyricsEntry>): List<LyricsEntry> {
    val lines = LyricsUtils.filterCreditLines(entries).filterNot { it.isBackground }.sortedBy { it.time }
    return lines.filterIndexed { index, line ->
        line.text.isNotBlank() || (lines.getOrNull(index + 1)?.time ?: Long.MAX_VALUE) - line.time >= LYRIC_GAP_MIN_MS
    }
}

/**
 * The line being sung, as the lock screen and the music player show it above the title: filled word
 * by word with the lyrics animation the user chose, crossfading from line to line and gone before the
 * first line, in breaks of five seconds or more and after the last line (#2439). [positionKey] moves
 * with the player's once-a-second position, so a seek is picked up within a second. Hosts pass the user's
 * Lyrics colour as [color].
 */
@Composable
internal fun PlayerLyricLine(
    lyrics: SyncedLines,
    isPlaying: Boolean,
    positionKey: Long,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    color: Color = MaterialTheme.colorScheme.onSurface,
    minHeight: Dp = PlayerLyricLineMinHeight,
    onSungChange: (Boolean) -> Unit = {},
) {
    val style =
        MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.Bold,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    SyncedLyricLine(
        lyrics = lyrics,
        isPlaying = isPlaying,
        positionKey = positionKey,
        style = style,
        sungColor = color,
        unsungColor = color.copy(alpha = SYNCED_LINE_UNSUNG_ALPHA),
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight),
        active = active,
        clearInGaps = true,
        onSungChange = onSungChange,
        empty = {},
    )
}
