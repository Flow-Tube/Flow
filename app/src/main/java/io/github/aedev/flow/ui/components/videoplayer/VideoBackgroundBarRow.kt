package io.github.aedev.flow.ui.components.videoplayer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.MiniBarSwipeAction
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.ui.components.shared.MediaPlayPauseButton
import io.github.aedev.flow.ui.components.shared.MediaThumbnail
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val PROGRESS_INTERVAL_MS = 1_000L

@Composable
internal fun BackgroundBarContent(
    video: Video,
    isPlaying: Boolean,
    isBuffering: Boolean,
    hasQueue: Boolean,
    actions: VideoBarSwipeActions,
    barWidthPx: () -> Float,
    barHeightPx: Float,
    frame: () -> BackgroundBarExpandFrame,
) {
    val chrome = Modifier.graphicsLayer { alpha = frame().chromeAlpha }
    Box(
        modifier =
            Modifier.layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(barWidthPx().roundToInt(), barHeightPx.roundToInt()))
                layout(placeable.width, placeable.height) { placeable.place(0, 0) }
            },
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = ThumbnailStart, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(modifier = Modifier.width(ThumbnailWidth))
            Column(modifier = Modifier.weight(1f).then(chrome)) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = video.channelName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (hasQueue) {
                BarSkipButton(MiniBarSwipeAction.PREVIOUS, actions, chrome)
            }
            MediaPlayPauseButton(
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                onClick = {
                    val manager = EnhancedPlayerManager.getInstance()
                    if (isPlaying) manager.pause() else manager.play()
                },
                modifier = chrome,
            )
            if (hasQueue) {
                BarSkipButton(MiniBarSwipeAction.NEXT, actions, chrome)
            }
        }
        BackgroundBarProgress(
            isPlaying = isPlaying,
            modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp).then(chrome),
        )
    }
    MediaThumbnail(
        videoId = video.id,
        thumbnailUrl = video.thumbnailUrl,
        width = ThumbnailWidth,
        shape = MaterialTheme.shapes.medium,
        modifier =
            Modifier.layout { measurable, _ ->
                val thumbnail = frame().thumbnail
                val placeable =
                    measurable.measure(
                        Constraints.fixed(
                            thumbnail.width.roundToInt().coerceAtLeast(1),
                            thumbnail.height.roundToInt().coerceAtLeast(1),
                        ),
                    )
                layout(placeable.width, placeable.height) {
                    placeable.place(thumbnail.left.roundToInt(), thumbnail.top.roundToInt())
                }
            },
    )
}

/** Previous or next in the queue, through the same calls as the bar's swipes and the notification. */
@Composable
private fun BarSkipButton(
    action: MiniBarSwipeAction,
    actions: VideoBarSwipeActions,
    modifier: Modifier,
) {
    IconButton(
        onClick = { actions.commit(action)?.perform?.invoke() },
        enabled = actions.isAvailable(action),
        modifier = modifier,
    ) {
        Icon(
            imageVector = if (action == MiniBarSwipeAction.NEXT) Icons.Rounded.SkipNext else Icons.Rounded.SkipPrevious,
            contentDescription = stringResource(if (action == MiniBarSwipeAction.NEXT) R.string.next else R.string.previous),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Playback progress along the bottom edge. Nothing publishes the position while the player is
 * hidden, so it is read once a second, and only while the video plays and the app is in view.
 */
@Composable
private fun BackgroundBarProgress(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val playback by rememberPolledPlayback(isPlaying)
    LinearProgressIndicator(
        progress = { playback.fraction },
        modifier = modifier.fillMaxWidth().height(2.dp),
        color = MaterialTheme.colorScheme.primary,
        trackColor = Color.Transparent,
        drawStopIndicator = {},
        gapSize = 0.dp,
    )
}

@Immutable
internal data class PolledPlayback(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val fraction: Float get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** The background video's position, read once a second while it plays and the screen is started. */
@Composable
internal fun rememberPolledPlayback(isPlaying: Boolean): State<PolledPlayback> {
    val playback = remember { mutableStateOf(PolledPlayback()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(isPlaying, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val manager = EnhancedPlayerManager.getInstance()
                playback.value = PolledPlayback(manager.getCurrentPosition(), manager.getDuration())
                if (isPlaying) delay(PROGRESS_INTERVAL_MS)
            } while (isPlaying)
        }
    }
    return playback
}
