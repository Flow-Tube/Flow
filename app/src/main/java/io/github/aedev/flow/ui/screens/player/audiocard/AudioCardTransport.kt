package io.github.aedev.flow.ui.screens.player.audiocard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MiniBarSwipeAction
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.ui.components.shared.MediaPlayPauseButton
import io.github.aedev.flow.ui.components.shared.MediaSeekBar
import io.github.aedev.flow.ui.components.videoplayer.PolledPlayback
import io.github.aedev.flow.ui.components.videoplayer.VideoBarSwipeActions
import io.github.aedev.flow.utils.formatDurationMillis

/** Seek bar, then previous, play and next, through the same calls as the audio bar's swipes. */
@Composable
internal fun AudioCardTransport(
    playback: () -> PolledPlayback,
    isPlaying: Boolean,
    isBuffering: Boolean,
    actions: VideoBarSwipeActions,
    modifier: Modifier = Modifier,
) {
    val manager = EnhancedPlayerManager.getInstance()
    var scrubFraction by remember { mutableStateOf<Float?>(null) }

    // Transport follows the timeline, as in the main player: time and skips run left to right.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier = modifier.fillMaxWidth()) {
            val current = playback()
            MediaSeekBar(
                value = { scrubFraction ?: playback().fraction },
                onValueChange = { scrubFraction = it },
                onValueChangeFinished = {
                    scrubFraction?.let { manager.seekTo((it * playback().durationMs).toLong()) }
                    scrubFraction = null
                },
                enabled = current.durationMs > 0L,
                duration = current.durationMs,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = formatDurationMillis(current.positionMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = { actions.commit(MiniBarSwipeAction.PREVIOUS)?.perform?.invoke() },
                    enabled = actions.isAvailable(MiniBarSwipeAction.PREVIOUS),
                ) {
                    Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(R.string.previous))
                }
                MediaPlayPauseButton(
                    isPlaying = isPlaying,
                    isBuffering = isBuffering,
                    onClick = { if (isPlaying) manager.pause() else manager.play() },
                )
                IconButton(
                    onClick = { actions.commit(MiniBarSwipeAction.NEXT)?.perform?.invoke() },
                    enabled = actions.isAvailable(MiniBarSwipeAction.NEXT),
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.next))
                }
                Text(
                    text = formatDurationMillis(current.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
