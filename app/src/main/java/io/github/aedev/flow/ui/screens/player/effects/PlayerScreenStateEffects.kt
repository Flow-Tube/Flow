package io.github.aedev.flow.ui.screens.player.effects

import androidx.compose.runtime.Composable
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerPreferencesState

/** Keeps the screen state's zoom, caption style, brightness and touch lock in step with the video and the settings. */
@Composable
internal fun PlayerScreenStateEffects(
    videoId: String,
    spherical: Boolean,
    screenState: PlayerScreenState,
    prefs: VideoPlayerPreferencesState,
    onResetVideoAspectRatio: () -> Unit,
) {
    PlayerZoomEffects(
        videoId = videoId,
        spherical = spherical,
        screenState = screenState,
        onResetVideoAspectRatio = onResetVideoAspectRatio,
    )

    PlayerSubtitleEffects(
        screenState = screenState,
        savedSubtitleStyle = prefs.savedSubtitleStyle,
    )

    PlayerBrightnessRestoreEffect(
        screenState = screenState,
        rememberBrightnessEnabled = prefs.rememberBrightnessEnabled,
        rememberedBrightnessLevel = prefs.rememberedBrightnessLevel,
    )

    TouchLockDisableEffect(
        screenState = screenState,
        lockModeEnabled = prefs.lockModeEnabled,
    )
}
