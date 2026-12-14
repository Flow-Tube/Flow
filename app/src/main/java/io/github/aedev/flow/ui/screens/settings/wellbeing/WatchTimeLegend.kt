package io.github.aedev.flow.ui.screens.settings.wellbeing

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.stats.spentTimeLabel

private val SwatchSize = 10.dp
private val SwatchGap = 6.dp
private val LegendSpacing = 16.dp

/**
 * The colour of device [index] in the week chart: 0 is this device, then the other devices in order.
 * A chosen day takes each role's full colour, the other days its container. Alone, this device keeps the
 * chart's original pair. Not tertiary: Flow's palettes make it the same as secondary.
 */
@Composable
internal fun watchTimeSeriesColor(
    index: Int,
    chosen: Boolean,
    alone: Boolean,
): Color {
    val scheme = MaterialTheme.colorScheme
    return when (index) {
        0 -> {
            if (chosen) {
                scheme.primary
            } else if (alone) {
                scheme.secondaryContainer
            } else {
                scheme.primaryContainer
            }
        }

        1 -> {
            if (chosen) scheme.secondary else scheme.secondaryContainer
        }

        else -> {
            if (chosen) scheme.outline else scheme.outlineVariant
        }
    }
}

/** The names of this device and [otherDevices], in the order of [DayWatchTime.otherMillis]. */
@Composable
internal fun deviceNames(otherDevices: List<String>): List<String> =
    listOf(stringResource(R.string.settings_watch_time_this_device)) + otherDevices

/** Which colour stands for which device, with each one's time on [day]. */
@Composable
internal fun WatchTimeLegend(
    otherDevices: List<String>,
    day: DayWatchTime,
    modifier: Modifier = Modifier,
) {
    val times = listOf(day.millis) + otherDevices.indices.map { day.otherMillis.getOrElse(it) { 0L } }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(LegendSpacing),
        verticalArrangement = Arrangement.spacedBy(SwatchGap),
    ) {
        deviceNames(otherDevices).forEachIndexed { index, name ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SwatchGap)) {
                Box(
                    Modifier
                        .size(SwatchSize)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .background(watchTimeSeriesColor(index, chosen = true, alone = false)),
                )
                Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    spentTimeLabel(times[index]),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
