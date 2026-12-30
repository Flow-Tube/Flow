package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object NetworkIndex {
    private val page = SettingsDestination.NETWORK

    private fun entry(
        key: String,
        title: Int,
        section: Int,
        summary: Int? = null,
        keywords: Int = R.string.settings_keywords_network,
    ) = SettingEntry(
        key = "network.$key",
        title = title,
        summary = summary,
        section = section,
        keywords = keywords,
        destination = page,
    )

    val enabled = entry("enabled", R.string.proxy_settings_enabled, R.string.proxy_settings_title, R.string.proxy_settings_enabled_subtitle)
    val type = entry("type", R.string.proxy_settings_type, R.string.proxy_settings_title)
    val bypassOnVpn =
        entry("bypass_vpn", R.string.proxy_settings_bypass_vpn, R.string.proxy_settings_title, R.string.proxy_settings_bypass_vpn_subtitle)

    /** A status row shown only while a VPN pauses the proxy, so it is left out of search. */
    val vpnPaused =
        entry("vpn_paused", R.string.proxy_settings_vpn_paused, R.string.proxy_settings_title, R.string.proxy_settings_vpn_paused_subtitle)
    val host = entry("host", R.string.proxy_settings_host, R.string.settings_section_proxy_server)
    val port = entry("port", R.string.proxy_settings_port, R.string.settings_section_proxy_server)
    val username = entry("username", R.string.proxy_settings_username, R.string.settings_section_proxy_sign_in)
    val password = entry("password", R.string.proxy_settings_password, R.string.settings_section_proxy_sign_in)

    val streamClient =
        entry(
            "stream_client",
            R.string.settings_stream_client,
            R.string.settings_section_stream_client,
            keywords = R.string.settings_keywords_stream_client,
        )

    val videoInstance =
        entry(
            "video_instance",
            R.string.video_instance_title,
            R.string.settings_section_video_instance,
            keywords = R.string.settings_keywords_video_instance,
        )

    /** Shown only once an instance is set, so it is left out of search. */
    val videoInstanceUse = entry("video_instance_use", R.string.video_instance_use, R.string.settings_section_video_instance)

    val all = listOf(streamClient, videoInstance, enabled, type, bypassOnVpn, host, port, username, password)
}
