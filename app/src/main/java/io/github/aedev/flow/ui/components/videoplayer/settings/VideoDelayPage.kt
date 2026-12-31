package io.github.aedev.flow.ui.components.videoplayer.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.VideoDelaySettings
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSwitchRow
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape

@Composable
internal fun VideoDelayPage(
    saved: VideoDelaySettings,
    onPreview: (Int?) -> Unit,
    onCommit: (Int) -> Unit,
    onBluetoothOnlyChange: (Boolean) -> Unit,
) {
    val input = rememberTextFieldState(saved.milliseconds.toString())
    DisposableEffect(onPreview) {
        onDispose { onPreview(null) }
    }
    VideoDelayEditor(
        input = input,
        onPreview = onPreview,
        onCommit = onCommit,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    FlowRowGroup {
        FlowSwitchRow(
            title = stringResource(R.string.video_delay_bluetooth_only),
            supportingText = stringResource(R.string.video_delay_bluetooth_summary),
            checked = saved.bluetoothOnly,
            onCheckedChange = onBluetoothOnlyChange,
            shape = flowRowGroupShape(0, 1),
        )
    }
}
