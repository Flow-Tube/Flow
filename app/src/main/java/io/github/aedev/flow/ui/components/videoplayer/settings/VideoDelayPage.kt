package io.github.aedev.flow.ui.components.videoplayer.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.VideoDelayPreferences
import io.github.aedev.flow.player.renderer.VideoDelay
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSwitchRow
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@Composable
private fun sharedVideoDelayViewModel(): VideoDelayViewModel {
    val activity = LocalContext.current as? ComponentActivity
    return if (activity != null) hiltViewModel(activity) else hiltViewModel()
}

@Composable
internal fun VideoDelayPage(viewModel: VideoDelayViewModel = sharedVideoDelayViewModel()) {
    val timing by viewModel.timing.collectAsStateWithLifecycle()
    val saved = timing ?: return
    val input = rememberTextFieldState(saved.milliseconds.toString())
    DisposableEffect(viewModel) {
        onDispose { viewModel.preview(null) }
    }
    VideoDelayEditor(
        input = input,
        onPreview = viewModel::preview,
        onCommit = viewModel::commit,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    FlowRowGroup {
        FlowSwitchRow(
            title = stringResource(R.string.video_delay_bluetooth_only),
            supportingText = stringResource(R.string.video_delay_bluetooth_summary),
            checked = saved.bluetoothOnly,
            onCheckedChange = viewModel::setBluetoothOnly,
            shape = flowRowGroupShape(0, 1),
        )
    }
}

@HiltViewModel
internal class VideoDelayViewModel
    @Inject
    constructor(
        private val preferences: VideoDelayPreferences,
        private val delay: VideoDelay,
    ) : ViewModel() {
        val timing = preferences.timing.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0), null)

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
