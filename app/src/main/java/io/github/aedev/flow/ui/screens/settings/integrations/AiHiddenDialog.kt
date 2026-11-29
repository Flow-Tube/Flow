package io.github.aedev.flow.ui.screens.settings.integrations

import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.contentfilter.aislist.AiHiddenEntries
import io.github.aedev.flow.data.contentfilter.aislist.AiHiddenEntry
import io.github.aedev.flow.data.contentfilter.aislist.AiHideCounts
import io.github.aedev.flow.ui.components.shared.FlowAlertDialog
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val LineSpacing = 8.dp
private val ListMaxHeight = 280.dp
private const val CHANNEL_KEY = "channel"
private const val ARTIST_KEY = "artist"

/**
 * The counts behind the Hidden for you row, what they hid with a way to show each again, and a way
 * to start counting again.
 */
@Composable
internal fun AiHiddenDialog(
    counts: AiHideCounts,
    channelsOn: Boolean,
    musicOn: Boolean,
    entries: AiHiddenEntries,
    onShow: (AiHiddenEntry) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val since = counts.sinceMs
    val channels = if (channelsOn) entries.channels else emptyList()
    val artists = if (musicOn) entries.artists else emptyList()
    FlowAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_hidden_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(LineSpacing)) {
                if (since == null) {
                    Text(stringResource(R.string.ai_hidden_none), style = MaterialTheme.typography.bodyMedium)
                } else {
                    if (channelsOn) Text(channelCount(counts.channels), style = MaterialTheme.typography.titleMedium)
                    if (musicOn) Text(artistCount(counts.artists), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.ai_hidden_since, sinceDate(since)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (channels.isNotEmpty() || artists.isNotEmpty()) AiHiddenList(channels, artists, onShow)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_close)) } },
        dismissButton = { TextButton(onClick = onReset, enabled = since != null) { Text(stringResource(R.string.reset)) } },
    )
}

@Composable
private fun AiHiddenList(
    channels: List<AiHiddenEntry>,
    artists: List<AiHiddenEntry>,
    onShow: (AiHiddenEntry) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = ListMaxHeight)) {
        hiddenGroup(R.string.ai_hidden_channels_header, CHANNEL_KEY, channels, onShow)
        hiddenGroup(R.string.ai_hidden_artists_header, ARTIST_KEY, artists, onShow)
    }
}

private fun LazyListScope.hiddenGroup(
    @StringRes header: Int,
    keyPrefix: String,
    entries: List<AiHiddenEntry>,
    onShow: (AiHiddenEntry) -> Unit,
) {
    if (entries.isEmpty()) return
    item(key = keyPrefix) {
        Text(
            stringResource(header),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = LineSpacing),
        )
    }
    items(entries, key = { "$keyPrefix:${it.id}" }) { entry ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.name.ifBlank { entry.id },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onShow(entry) }) { Text(stringResource(R.string.ai_hidden_show)) }
        }
    }
}

/** "38 channels and 12 artists since 29 Nov" for the switches that are on; null while both are off. */
@Composable
internal fun aiHiddenText(
    counts: AiHideCounts,
    channelsOn: Boolean,
    musicOn: Boolean,
): String? {
    if (!channelsOn && !musicOn) return null
    val since = counts.sinceMs ?: return stringResource(R.string.ai_hidden_none)
    val date = sinceDate(since)
    return when (aiHiddenParts(counts.channels, counts.artists, channelsOn, musicOn)) {
        AiHiddenParts.BOTH -> {
            stringResource(R.string.ai_hidden_both_since, channelCount(counts.channels), artistCount(counts.artists), date)
        }

        AiHiddenParts.CHANNELS -> {
            stringResource(R.string.ai_hidden_counts_since, channelCount(counts.channels), date)
        }

        AiHiddenParts.ARTISTS -> {
            stringResource(R.string.ai_hidden_counts_since, artistCount(counts.artists), date)
        }
    }
}

internal enum class AiHiddenParts {
    CHANNELS,
    ARTISTS,
    BOTH,
}

/** The counts the row names: each switch that is on, leaving out a zero while the other count is not. */
internal fun aiHiddenParts(
    channels: Int,
    artists: Int,
    channelsOn: Boolean,
    musicOn: Boolean,
): AiHiddenParts {
    val withChannels = channelsOn && (channels > 0 || !musicOn)
    val withArtists = musicOn && (artists > 0 || !withChannels)
    return when {
        withChannels && withArtists -> AiHiddenParts.BOTH
        withChannels -> AiHiddenParts.CHANNELS
        else -> AiHiddenParts.ARTISTS
    }
}

@Composable
private fun channelCount(count: Int): String =
    pluralStringResource(R.plurals.ai_hidden_channels, count, NumberFormat.getIntegerInstance().format(count))

@Composable
private fun artistCount(count: Int): String =
    pluralStringResource(R.plurals.ai_hidden_artists, count, NumberFormat.getIntegerInstance().format(count))

@Composable
private fun sinceDate(sinceMs: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(sinceMs, locale) { shortDate(sinceMs, locale) }
}

/** Day and month in the viewer's own order, with the year only when it is not this year. */
private fun shortDate(
    epochMs: Long,
    locale: Locale,
): String {
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val skeleton = if (date.year == LocalDate.now(zone).year) "MMMd" else "yMMMd"
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}
