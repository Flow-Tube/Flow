package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.data.lyrics.LyricsUtils

/** Room for a line that wraps once, so a long line doesn't move the controls. */
internal val PlayerLyricLineMinHeight = 64.dp

/** The lines a single lyric line shows: credits, background vocals and blank breaks dropped, in time order. */
internal fun playerLyricLineEntries(entries: List<LyricsEntry>): List<LyricsEntry> =
    LyricsUtils.filterCreditLines(entries).filterNot { it.isBackground || it.text.isBlank() }.sortedBy { it.time }

/**
 * The line being sung, as the lock screen and the music player show it under the title: filled word
 * by word with the lyrics animation the user chose, and a music note between lines. [positionKey]
 * moves with the player's once-a-second position, so a seek is picked up within a second.
 */
@Composable
internal fun PlayerLyricLine(
    lyrics: SyncedLines,
    isPlaying: Boolean,
    positionKey: Long,
    modifier: Modifier = Modifier,
    active: Boolean = true,
    minHeight: Dp = PlayerLyricLineMinHeight,
) {
    val style =
        MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Bold,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    val sung = MaterialTheme.colorScheme.onSurface
    val unsung = sung.copy(alpha = SYNCED_LINE_UNSUNG_ALPHA)
    SyncedLyricLine(
        lyrics = lyrics,
        isPlaying = isPlaying,
        positionKey = positionKey,
        style = style,
        sungColor = sung,
        unsungColor = unsung,
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight),
        active = active,
        empty = { Text(text = MUSIC_NOTE, style = style, color = unsung) },
    )
}

private const val MUSIC_NOTE = "♪"
