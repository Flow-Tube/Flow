package io.github.aedev.flow.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay

/**
 * The wall clock for a countdown to [deadlineMs], read again every [periodMs].
 *
 * It ticks only while the screen is started and the deadline is still ahead. A countdown left ticking
 * on a timer runs on behind a locked phone, since stopping the app does not pause a delay, and runs on
 * for good once it has reached zero. Coming back to the foreground reads the clock at once, so the
 * time shown is never the one from before the app was left. A null deadline reads the clock once.
 */
@Composable
fun rememberWallClockUntil(
    deadlineMs: Long?,
    periodMs: Long = SECOND_MS,
    clock: () -> Long = System::currentTimeMillis,
): LongState {
    val readClock by rememberUpdatedState(clock)
    val now = remember(deadlineMs) { mutableLongStateOf(clock()) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle
        .currentStateAsState()
    val started by remember { derivedStateOf { lifecycleState.isAtLeast(Lifecycle.State.STARTED) } }

    LaunchedEffect(deadlineMs, started, periodMs) {
        if (deadlineMs == null || !started) return@LaunchedEffect
        now.longValue = readClock()
        while (now.longValue < deadlineMs) {
            delay(periodMs)
            now.longValue = readClock()
        }
    }
    return now
}

private const val SECOND_MS = 1_000L
