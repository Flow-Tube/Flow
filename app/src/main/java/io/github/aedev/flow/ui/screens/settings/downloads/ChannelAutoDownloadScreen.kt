package io.github.aedev.flow.ui.screens.settings.downloads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.notification.BackgroundWorkPolicy
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.choice
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.screens.settings.index.ChannelAutoDownloadIndex
import io.github.aedev.flow.ui.screens.settings.notifications.SubscriptionCheckIntervalDialog
import io.github.aedev.flow.ui.screens.settings.notifications.subscriptionCheckIntervalLabel

private enum class ChannelAutoDownloadPicker { QUALITY, INTERVAL }

/** New uploads from the channels the viewer picks, downloaded as the subscription check finds them (#2021). */
@Composable
internal fun ChannelAutoDownloadScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: ChannelAutoDownloadViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val interval by viewModel.intervalMinutes.collectAsStateWithLifecycle()
    val backgroundAllowed by viewModel.backgroundAllowed.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val chosen by viewModel.chosen.collectAsStateWithLifecycle()
    var picker by rememberSaveable { mutableStateOf<ChannelAutoDownloadPicker?>(null) }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshBackgroundWork()
        onPauseOrDispose { }
    }

    val intervalSummary = stringResource(R.string.channel_auto_download_interval_summary, subscriptionCheckIntervalLabel(interval))
    val restrictedTitle = stringResource(R.string.notif_background_restricted_title)
    val restrictedBody = stringResource(R.string.notif_background_restricted_subtitle)
    val noChannels = stringResource(R.string.channel_auto_download_no_channels)
    val chosenCount = channels.count { it.channelId in chosen }

    SettingsPage(
        title = stringResource(R.string.channel_auto_download_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        group(key = "channel_auto_download.main") {
            switch(
                ChannelAutoDownloadIndex.enabled,
                enabled,
                { on ->
                    viewModel.setEnabled(on)
                    if (on && !backgroundAllowed) BackgroundWorkPolicy.requestUnrestrictedBackgroundWork(context)
                },
                icon = Icons.Outlined.DownloadForOffline,
            )
            if (enabled && !backgroundAllowed) {
                row("channel_auto_download.restricted") { shape ->
                    FlowNavRow(
                        title = restrictedTitle,
                        supportingText = restrictedBody,
                        leadingIcon = Icons.Outlined.BatteryAlert,
                        showChevron = false,
                        shape = shape,
                        onClick = { BackgroundWorkPolicy.requestUnrestrictedBackgroundWork(context) },
                    )
                }
            }
            choice(
                ChannelAutoDownloadIndex.quality,
                onClick = { picker = ChannelAutoDownloadPicker.QUALITY },
                enabled = enabled,
                icon = Icons.Outlined.HighQuality,
            ) { stringResource(channelAutoDownloadQualityLabel(quality)) }
            switch(
                ChannelAutoDownloadIndex.shorts,
                viewModel.shorts,
                viewModel::setShorts,
                enabled = enabled,
                icon = Icons.Outlined.Slideshow,
            )
            switch(
                ChannelAutoDownloadIndex.wifiOnly,
                viewModel.wifiOnly,
                viewModel::setWifiOnly,
                enabled = enabled,
                icon = Icons.Outlined.Wifi,
            )
            nav(
                ChannelAutoDownloadIndex.interval,
                value = intervalSummary,
                enabled = enabled,
                showChevron = false,
                icon = Icons.Outlined.Schedule,
                onClick = { picker = ChannelAutoDownloadPicker.INTERVAL },
            )
        }
        item("channel_auto_download.check_now") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                FilledTonalButton(onClick = viewModel::checkNow, enabled = enabled && chosenCount > 0) {
                    Text(stringResource(R.string.channel_auto_download_check_now))
                }
            }
        }
        header(ChannelAutoDownloadIndex.channels.key) {
            stringResource(R.string.channel_auto_download_channels_count, chosenCount, channels.size)
        }
        group(key = "channel_auto_download.channel_rows") {
            if (channels.isEmpty()) {
                row("channel_auto_download.no_channels") { shape ->
                    FlowNavRow(title = noChannels, onClick = {}, enabled = false, showChevron = false, shape = shape)
                }
            }
            channels.forEach { channel ->
                row("channel_auto_download.channel.${channel.channelId}") { shape ->
                    ChannelAutoDownloadRow(
                        channel = channel,
                        checked = channel.channelId in chosen,
                        enabled = enabled,
                        onCheckedChange = { viewModel.setChannel(channel.channelId, it) },
                        shape = shape,
                    )
                }
            }
        }
    }

    when (picker) {
        ChannelAutoDownloadPicker.QUALITY -> {
            ChannelAutoDownloadQualityDialog(
                selected = quality,
                onSelect = viewModel::setQuality,
                onDismiss = { picker = null },
            )
        }

        ChannelAutoDownloadPicker.INTERVAL -> {
            SubscriptionCheckIntervalDialog(
                selected = interval,
                onSelect = viewModel::setInterval,
                onDismiss = { picker = null },
            )
        }

        null -> {}
    }
}
