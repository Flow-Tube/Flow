package io.github.aedev.flow.ui.screens.player

import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.player.state.EnhancedPlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/** Applies the Live chat settings for as long as [scope] lives; background loading rests while the video is paused. */
internal fun LiveChatController.followSettings(
    preferences: PlayerPreferences,
    playerState: Flow<EnhancedPlayerState>,
    scope: CoroutineScope,
) {
    preferences.liveChatEnabled.onEach(::setEnabled).launchIn(scope)
    combine(preferences.liveChatInBackground, playerState.map { it.playWhenReady }) { wanted, playing -> wanted && playing }
        .distinctUntilChanged()
        .onEach(::setBackgroundLoading)
        .launchIn(scope)
}
