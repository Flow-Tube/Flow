package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object ChannelAutoDownloadIndex {
    private val page = SettingsDestination.CHANNEL_AUTO_DOWNLOAD

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "channel_auto_download.$key",
        title = title,
        summary = summary,
        section = R.string.channel_auto_download_title,
        keywords = R.string.channel_auto_download_keywords,
        destination = page,
    )

    val enabled = entry("enabled", R.string.channel_auto_download_enabled, R.string.channel_auto_download_enabled_summary)
    val quality = entry("quality", R.string.channel_auto_download_quality)
    val shorts = entry("shorts", R.string.channel_auto_download_shorts, R.string.channel_auto_download_shorts_summary)
    val wifiOnly = entry("wifi_only", R.string.channel_auto_download_wifi_only, R.string.channel_auto_download_wifi_only_summary)
    val interval = entry("interval", R.string.channel_auto_download_interval)
    val channels = entry("channels", R.string.channel_auto_download_channels)

    val all = listOf(enabled, quality, shorts, wifiOnly, interval, channels)
}
