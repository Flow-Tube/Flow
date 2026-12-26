package io.github.aedev.flow.ui.components.musicplayer.common

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.aedev.flow.player.EnhancedMusicPlayerManager

/**
 * Holds the player's precise position tick while the screen that draws it is started. A screen kept
 * composed behind a locked phone lets go, so the player falls back to its one-second tick.
 */
@Composable
internal fun PreciseProgressWhileStarted(
    acquire: () -> Unit = EnhancedMusicPlayerManager::acquirePreciseProgress,
    release: () -> Unit = EnhancedMusicPlayerManager::releasePreciseProgress,
) {
    LifecycleStartEffect(Unit) {
        acquire()
        onStopOrDispose { release() }
    }
}
