package io.github.aedev.flow.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.local.VideoDelayPreferences
import io.github.aedev.flow.data.local.VideoDelaySettings
import io.github.aedev.flow.player.renderer.VideoDelay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class VideoDelayUiState(
    val timing: VideoDelaySettings? = null,
    val showButton: Boolean = false,
    val showInMenu: Boolean = false,
) {
    val menuDelayMs: Int? get() = if (showInMenu) timing?.milliseconds else null
}

@HiltViewModel
internal class VideoDelayViewModel
    @Inject
    constructor(
        private val preferences: VideoDelayPreferences,
        private val delay: VideoDelay,
    ) : ViewModel() {
        val uiState: StateFlow<VideoDelayUiState> =
            combine(preferences.timing, preferences.showButton, preferences.showInMenu, ::VideoDelayUiState)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), VideoDelayUiState())

        fun preview(ms: Int?) = delay.preview(ms)

        fun commit(ms: Int) {
            viewModelScope.launch {
                try {
                    preferences.setDelayMs(ms)
                } finally {
                    delay.finishPreview(ms)
                }
            }
        }

        fun setBluetoothOnly(value: Boolean) {
            viewModelScope.launch { preferences.setBluetoothOnly(value) }
        }
    }
