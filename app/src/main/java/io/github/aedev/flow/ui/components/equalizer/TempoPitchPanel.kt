package io.github.aedev.flow.ui.components.equalizer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSectionHeader
import io.github.aedev.flow.ui.components.shared.MediaPlaybackSpeedPicker
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import kotlin.math.roundToInt

private const val ROWS = 3
private const val PITCH_STEPS = 23
private val PitchRange = -12f..12f
private val SliderRowPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

/** Speed, pitch in semitones, and a reset for both, under [EqQuickPanel] in the music and the video player. */
@Composable
internal fun TempoPitchPanel(
    speed: Float,
    pitch: Float,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReset: () -> Unit,
    onSpeedChangeFinished: (Float) -> Unit = {},
    onPitchChangeFinished: () -> Unit = {},
) {
    val context = LocalContext.current
    val preferences = remember { PlayerPreferences(context) }
    val customSpeedsEnabled by preferences.customSpeedsEnabled.collectAsState(initial = false)
    val customSpeedPresetsRaw by preferences.customSpeedPresets.collectAsState(initial = "")

    FlowSectionHeader(stringResource(R.string.label_tempo_pitch))
    FlowRowGroup {
        PanelRow(shape = flowRowGroupShape(0, ROWS)) {
            MediaPlaybackSpeedPicker(
                currentSpeed = speed,
                sliderEnabled = true,
                customSpeedsEnabled = customSpeedsEnabled,
                customSpeedPresetsRaw = customSpeedPresetsRaw,
                onSpeedSelected = onSpeedChange,
                onSliderSelectionFinished = onSpeedChangeFinished,
            )
        }
        PanelRow(shape = flowRowGroupShape(1, ROWS)) {
            Column(modifier = Modifier.fillMaxWidth().padding(SliderRowPadding)) {
                Text(stringResource(R.string.template_pitch, pitch.roundToInt()), style = MaterialTheme.typography.bodyLarge)
                Slider(
                    value = pitch,
                    onValueChange = onPitchChange,
                    onValueChangeFinished = onPitchChangeFinished,
                    valueRange = PitchRange,
                    steps = PITCH_STEPS,
                )
            }
        }
        FlowNavRow(
            title = stringResource(R.string.action_reset),
            onClick = onReset,
            leadingIcon = Icons.Filled.Refresh,
            showChevron = false,
            shape = flowRowGroupShape(2, ROWS),
        )
    }
}
