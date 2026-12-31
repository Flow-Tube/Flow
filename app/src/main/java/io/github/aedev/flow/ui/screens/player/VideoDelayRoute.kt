package io.github.aedev.flow.ui.screens.player

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.ui.components.videoplayer.settings.VideoDelayPage

@Composable
internal fun sharedVideoDelayViewModel(): VideoDelayViewModel =
    hiltViewModel(viewModelStoreOwner = checkNotNull(LocalActivity.current as? ComponentActivity))

@Composable
internal fun VideoDelayRoute(viewModel: VideoDelayViewModel = sharedVideoDelayViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saved = state.timing ?: return
    VideoDelayPage(
        saved = saved,
        onPreview = viewModel::preview,
        onCommit = viewModel::commit,
        onBluetoothOnlyChange = viewModel::setBluetoothOnly,
    )
}
