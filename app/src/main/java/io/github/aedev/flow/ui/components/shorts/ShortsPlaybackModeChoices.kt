package io.github.aedev.flow.ui.components.shorts

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSelectionRow
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import kotlin.math.roundToInt

internal const val SHORTS_AUTO_SCROLL_MIN = 5
internal const val SHORTS_AUTO_SCROLL_MAX = 20

private val AutoScrollSliderPadding = 20.dp

/** Loop, stop at the end, advance, or advance on a timer: the choices Settings and the Shorts menu both offer. */
@Composable
internal fun shortsPlaybackModeChoices(): List<FlowChoice<String>> =
    listOf(
        FlowChoice(SHORTS_PLAYBACK_LOOP, stringResource(R.string.player_settings_shorts_playback_mode_loop)),
        FlowChoice(SHORTS_PLAYBACK_ONCE, stringResource(R.string.player_settings_shorts_playback_mode_once)),
        FlowChoice(SHORTS_PLAYBACK_AUTO_NEXT, stringResource(R.string.player_settings_shorts_playback_mode_auto_next)),
        FlowChoice(SHORTS_PLAYBACK_AUTO_INTERVAL, stringResource(R.string.player_settings_shorts_playback_mode_auto_interval)),
    )

@Composable
internal fun shortsModeLabel(
    mode: String,
    seconds: Int,
): String =
    when (mode) {
        SHORTS_PLAYBACK_ONCE -> {
            stringResource(R.string.player_settings_shorts_playback_mode_once)
        }

        SHORTS_PLAYBACK_AUTO_NEXT -> {
            stringResource(R.string.player_settings_shorts_playback_mode_auto_next)
        }

        SHORTS_PLAYBACK_AUTO_INTERVAL -> {
            pluralStringResource(R.plurals.player_settings_shorts_playback_mode_auto_interval_summary, seconds, seconds)
        }

        else -> {
            stringResource(R.string.player_settings_shorts_playback_mode_loop)
        }
    }

/** The auto-scroll timer. It shows its value while dragged and commits when the drag ends. */
@Composable
internal fun ShortsAutoScrollSlider(
    seconds: Int,
    onCommitted: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember(seconds) { mutableFloatStateOf(seconds.toFloat()) }
    Column(modifier) {
        Text(
            text =
                pluralStringResource(
                    R.plurals.player_settings_shorts_auto_scroll_seconds_template,
                    draft.roundToInt(),
                    draft.roundToInt(),
                ),
            style = MaterialTheme.typography.labelLarge,
        )
        Slider(
            value = draft,
            onValueChange = { draft = it },
            onValueChangeFinished = { onCommitted(draft.roundToInt()) },
            valueRange = SHORTS_AUTO_SCROLL_MIN.toFloat()..SHORTS_AUTO_SCROLL_MAX.toFloat(),
            steps = SHORTS_AUTO_SCROLL_MAX - SHORTS_AUTO_SCROLL_MIN - 1,
        )
    }
}

/** The Shorts menu's playback mode page: the choices as rows, and the timer under them when it applies. */
@Composable
internal fun ShortsPlaybackModePage(
    mode: String,
    seconds: Int,
    onMode: (String) -> Unit,
    onSeconds: (Int) -> Unit,
) {
    val choices = shortsPlaybackModeChoices()
    FlowRowGroup {
        choices.forEachIndexed { index, choice ->
            FlowSelectionRow(
                title = choice.label,
                selected = choice.value == mode,
                onClick = { onMode(choice.value) },
                shape = flowRowGroupShape(index, choices.size),
            )
        }
    }
    if (mode == SHORTS_PLAYBACK_AUTO_INTERVAL) {
        ShortsAutoScrollSlider(seconds, onSeconds, Modifier.padding(AutoScrollSliderPadding))
    }
}
