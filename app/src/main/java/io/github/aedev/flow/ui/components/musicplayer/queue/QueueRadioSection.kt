package io.github.aedev.flow.ui.components.musicplayer.queue

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.pages.RadioFilter
import io.github.aedev.flow.ui.components.shared.FlowFilterChip
import io.github.aedev.flow.ui.components.shared.FlowSwitch

/**
 * The endless-radio switch, the station's [filters] and its suggestions under the queue. While [picked] is set the queue is in select mode:
 * the switch steps aside and a tap on a suggestion picks it, with [onToggle], instead of playing it.
 */
internal fun LazyListScope.queueRadioSection(
    radioTracks: List<MusicTrack>,
    filters: List<RadioFilter>,
    isPlaying: Boolean,
    isRadioLoading: Boolean,
    endlessRadioEnabled: Boolean,
    downloadedTrackIds: Set<String>,
    actions: QueueActions,
    picked: Set<String>?,
    onToggle: (String) -> Unit,
    onMenu: (MusicTrack) -> Unit,
) {
    val selecting = picked != null
    if (!selecting) {
        item(key = "endless_radio_toggle") {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .animateItem()
                        .padding(top = 10.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { actions.onToggleEndlessRadio(!endlessRadioEnabled) }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sensors,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(R.string.music_endless_radio_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                FlowSwitch(
                    checked = endlessRadioEnabled,
                    onCheckedChange = actions.onToggleEndlessRadio,
                )
            }
        }
    }

    if (!endlessRadioEnabled) return
    if (!selecting && filters.isNotEmpty()) {
        item(key = "radio_filters") {
            LazyRow(
                modifier = Modifier.fillMaxWidth().animateItem(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filters, key = { it.playlistId }) { filter ->
                    FlowFilterChip(label = filter.label, selected = filter.selected, onClick = { actions.onPickRadioFilter(filter) })
                }
            }
        }
    }
    itemsIndexed(radioTracks, key = { _, track -> radioKey(track) }) { _, track ->
        val key = radioKey(track)
        Box(modifier = Modifier.animateItem()) {
            QueueTrackRow(
                track = track,
                isCurrent = false,
                isPlaying = isPlaying,
                isRadioItem = true,
                isDragging = false,
                swipeEnabled = !selecting,
                isDownloaded = downloadedTrackIds.contains(track.videoId),
                leftSwipe = QueueRowSwipe.PLAY_NEXT,
                rightSwipe = QueueRowSwipe.ADD_TO_QUEUE,
                rowKey = key,
                onClick = { if (selecting) onToggle(key) else actions.onRadioTrackClick(track) },
                onSwipe = { swipe ->
                    if (swipe == QueueRowSwipe.PLAY_NEXT) {
                        actions.onPlayNextRadio(track)
                    } else {
                        actions.onAddRadioToQueue(track)
                    }
                },
                onMenu = if (selecting) null else ({ onMenu(track) }),
                selected = picked?.let { key in it },
            )
        }
    }
    if (!selecting && isRadioLoading && radioTracks.isEmpty()) {
        item(key = "radio_loading") {
            RadioLoadingRow()
        }
    }
}
