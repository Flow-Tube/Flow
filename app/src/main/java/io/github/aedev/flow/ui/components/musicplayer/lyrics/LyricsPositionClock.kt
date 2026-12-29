package io.github.aedev.flow.ui.components.musicplayer.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import io.github.aedev.flow.data.lyrics.LyricsEntry
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val TICK_MS = 80L

/**
 * Feeds [state] the lyric position: every 80 ms while playing, and on a seek or an offset change while
 * paused. It waits on a timer, which a stopped app does not pause by itself, so it stops while the panel
 * is hidden or the app is not started; the first pass after either ends reads the player again.
 */
@Composable
internal fun LyricsPositionClock(
    lines: List<LyricsEntry>,
    hasWordTimings: Boolean,
    active: Boolean,
    isPlaying: Boolean,
    syncOffsetMs: Long,
    state: LyricsPanelState,
    positionProvider: () -> Long,
    playerPosition: () -> Long = EnhancedMusicPlayerManager::getCurrentPosition,
    playerIsPlaying: () -> Boolean = EnhancedMusicPlayerManager::isPlaying,
    smoothLines: Boolean = false,
    lightsEarly: Boolean = smoothLines,
) {
    // A provider, not a value: the loop only needs the hosted position as a seed, so a new one must not restart it.
    val latestPositionProvider by rememberUpdatedState(positionProvider)
    val latestSyncOffsetMs by rememberUpdatedState(syncOffsetMs)
    val latestSmoothLines by rememberUpdatedState(smoothLines)
    val latestLightsEarly by rememberUpdatedState(lightsEarly)
    val lifecycleState = LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val started by remember(lifecycleState) { derivedStateOf { lifecycleState.value.isAtLeast(Lifecycle.State.STARTED) } }
    val running = active && started
    LaunchedEffect(lines, running, isPlaying) {
        if (lines.isEmpty() || !running) return@LaunchedEffect
        if (!isPlaying) {
            snapshotFlow { latestPositionProvider() to latestSyncOffsetMs }.collect { (_, offset) ->
                val position = playerPosition() + offset
                state.advance(lines, position, hasWordTimings, latestSmoothLines, latestLightsEarly)
            }
            return@LaunchedEffect
        }

        var lastPlayerPos =
            playerPosition().takeIf { it > 0 }
                ?: latestPositionProvider()
        var lastUpdateTime = System.currentTimeMillis()
        state.startTracking(lastPlayerPos)

        while (isActive) {
            delay(TICK_MS)
            val now = System.currentTimeMillis()
            val managerPosition = playerPosition()
            if (managerPosition != lastPlayerPos) {
                lastPlayerPos = managerPosition
                lastUpdateTime = now
            }
            val elapsed = now - lastUpdateTime
            val position =
                lastPlayerPos + (if (playerIsPlaying()) elapsed else 0L) + latestSyncOffsetMs

            state.advance(lines, position, hasWordTimings, latestSmoothLines, latestLightsEarly)
        }
    }
}
