package io.github.aedev.flow.ui.components.videoplayer.subtitle

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowConnectedToggleGroup
import io.github.aedev.flow.ui.components.shared.FlowToggleOption
import io.github.aedev.flow.ui.theme.SubtitleEdgeSwatches
import java.util.Locale

/** Lines or one rounded box, and in Box its corner radius, border width and border colour. */
@Composable
internal fun SubtitleBoxControls(
    style: SubtitleStyle,
    onStyleChange: (SubtitleStyle) -> Unit,
    onCustomBorderColor: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.subtitle_caption_box), style = MaterialTheme.typography.labelLarge)
        FlowConnectedToggleGroup(
            options =
                listOf(
                    FlowToggleOption(value = SubtitleBoxShape.LINES, label = stringResource(R.string.subtitle_box_lines)),
                    FlowToggleOption(value = SubtitleBoxShape.BOX, label = stringResource(R.string.subtitle_box_box)),
                ),
            selected = style.boxShape,
            onSelected = { onStyleChange(style.copy(boxShape = it)) },
        )
        if (style.boxShape == SubtitleBoxShape.BOX) {
            LabeledSlider(
                label = stringResource(R.string.subtitle_corner_radius_template, style.cornerRadius.toInt()),
                value = style.cornerRadius,
                onValueChange = { onStyleChange(style.copy(cornerRadius = it)) },
                valueRange = 0f..MAX_CORNER_RADIUS,
                steps = MAX_CORNER_RADIUS.toInt() - 1,
            )
            LabeledSlider(
                label =
                    stringResource(
                        R.string.subtitle_border_width_template,
                        String.format(Locale.getDefault(), "%.1f", style.borderWidth),
                    ),
                value = style.borderWidth,
                onValueChange = { onStyleChange(style.copy(borderWidth = it)) },
                valueRange = 0f..MAX_BORDER_WIDTH,
                steps = (MAX_BORDER_WIDTH / BORDER_STEP).toInt() - 1,
            )
            if (style.borderWidth > 0f) {
                SubtitleColorRow(
                    label = stringResource(R.string.subtitle_border_color),
                    swatches = SubtitleEdgeSwatches,
                    selected = style.borderColor,
                    onSelect = { onStyleChange(style.copy(borderColor = it)) },
                    onCustom = onCustomBorderColor,
                )
            }
        }
    }
}

private const val MAX_CORNER_RADIUS = 24f
private const val MAX_BORDER_WIDTH = 4f
private const val BORDER_STEP = 0.5f
