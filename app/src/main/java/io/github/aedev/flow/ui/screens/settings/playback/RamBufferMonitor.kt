package io.github.aedev.flow.ui.screens.settings.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.player.buffer.MemoryPressure
import io.github.aedev.flow.player.buffer.RamBufferSnapshot
import io.github.aedev.flow.ui.components.settings.dpadFocusStop
import java.util.Locale

private val BarHeight = 12.dp
private val MarkerWidth = 3.dp
private val LegendDot = 8.dp
private val LegendSpacing = 6.dp
private val LegendRowSpacing = 12.dp
private val TimelineSpacing = 8.dp
private const val US_PER_SECOND = 1_000_000.0
private const val BYTES_PER_MB = 1024L * 1024L

/** A read-only row of the page whose value comes from the running player. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RamBufferLiveRow(
    title: String,
    value: String,
    shape: Shape,
) {
    SegmentedListItem(
        modifier = Modifier.dpadFocusStop(shape),
        verticalAlignment = Alignment.CenterVertically,
        shapes = ListItemDefaults.shapes(shape = shape),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        supportingContent = { Text(value) },
    ) {
        Text(title)
    }
}

/** The retained window drawn to scale: what is gone, what is kept behind, the playback point, what is loaded ahead. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RamBufferTimelineRow(
    snapshot: RamBufferSnapshot?,
    shape: Shape,
) {
    SegmentedListItem(
        modifier = Modifier.dpadFocusStop(shape),
        shapes = ListItemDefaults.shapes(shape = shape),
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(TimelineSpacing), modifier = Modifier.padding(top = TimelineSpacing)) {
                TimelineBar(snapshot?.takeIf { it.active })
                TimelineLegend()
                Text(
                    stringResource(
                        R.string.ram_buffer_monitor_timeline_values,
                        secondsText(snapshot?.backwardUs ?: 0L),
                        secondsText(snapshot?.forwardUs ?: 0L),
                        secondsText(snapshot?.retainedUs ?: 0L),
                    ),
                )
            }
        },
    ) {
        Text(stringResource(R.string.ram_buffer_monitor_timeline))
    }
}

@Composable
private fun TimelineBar(snapshot: RamBufferSnapshot?) {
    val missing = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(BarHeight)
                .clip(CircleShape)
                .background(missing),
    ) {
        if (snapshot == null) return@Row
        val startUs = snapshot.playbackPositionUs - snapshot.backwardUs
        val loadedEndUs = snapshot.playbackPositionUs + snapshot.forwardUs
        val durationUs = snapshot.durationUs?.coerceAtLeast(loadedEndUs)
        segment(if (durationUs != null) startUs.coerceAtLeast(0L) else 0L, missing)
        segment(snapshot.backwardUs, MaterialTheme.colorScheme.tertiary)
        Box(Modifier.width(MarkerWidth).fillMaxHeight().background(MaterialTheme.colorScheme.onSurface))
        segment(snapshot.forwardUs, MaterialTheme.colorScheme.primary)
        segment(if (durationUs != null) durationUs - loadedEndUs else 0L, missing)
    }
}

@Composable
private fun RowScope.segment(
    lengthUs: Long,
    color: Color,
) {
    if (lengthUs <= 0L) return
    Box(Modifier.weight(lengthUs.toFloat()).fillMaxHeight().background(color))
}

@Composable
private fun TimelineLegend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(LegendRowSpacing)) {
        LegendItem(R.string.ram_buffer_legend_backward, MaterialTheme.colorScheme.tertiary)
        LegendItem(R.string.ram_buffer_legend_position, MaterialTheme.colorScheme.onSurface)
        LegendItem(R.string.ram_buffer_legend_forward, MaterialTheme.colorScheme.primary)
        LegendItem(R.string.ram_buffer_legend_missing, MaterialTheme.colorScheme.surfaceContainerHighest)
    }
}

@Composable
private fun LegendItem(
    label: Int,
    color: Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LegendSpacing)) {
        Box(Modifier.size(LegendDot).clip(CircleShape).background(color))
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun secondsText(us: Long): String =
    stringResource(R.string.settings_seconds_value, String.format(Locale.getDefault(), "%.0f", us / US_PER_SECOND))

@Composable
internal fun megabytesText(bytes: Long): String = stringResource(R.string.ram_buffer_megabytes, (bytes / BYTES_PER_MB).toInt())

@Composable
internal fun pressureText(snapshot: RamBufferSnapshot): String {
    val level =
        stringResource(
            when (snapshot.pressure) {
                MemoryPressure.NORMAL -> R.string.ram_buffer_pressure_normal
                MemoryPressure.MODERATE -> R.string.ram_buffer_pressure_moderate
                MemoryPressure.CRITICAL -> R.string.ram_buffer_pressure_critical
            },
        )
    return if (snapshot.systemLowMemory) stringResource(R.string.ram_buffer_pressure_system_low, level) else level
}

@Composable
internal fun refillText(snapshot: RamBufferSnapshot): String =
    stringResource(if (snapshot.refilling) R.string.ram_buffer_state_active else R.string.ram_buffer_state_idle)

@Composable
internal fun loadingText(snapshot: RamBufferSnapshot): String =
    stringResource(
        when {
            snapshot.loadingRequested -> R.string.ram_buffer_state_requested
            snapshot.memoryLimited -> R.string.ram_buffer_state_paused_memory
            else -> R.string.ram_buffer_state_paused
        },
    )
