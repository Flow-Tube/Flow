package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingAvailability
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object DiscordPresenceIndex {
    private val page = SettingsDestination.DISCORD_PRESENCE

    private fun entry(
        key: String,
        title: Int,
        section: Int,
    ) = SettingEntry(
        key = "discord_presence.$key",
        title = title,
        keywords = R.string.settings_keywords_discord_customize,
        section = section,
        availability = SettingAvailability.GithubOnly,
        destination = page,
    )

    val activityType = entry("activity_type", R.string.discord_activity_type, R.string.discord_customize_title)
    val name = entry("name", R.string.discord_template_name, R.string.discord_status_text)
    val details = entry("details", R.string.discord_template_details, R.string.discord_status_text)
    val state = entry("state", R.string.discord_template_state, R.string.discord_status_text)
    val imageText = entry("image_text", R.string.discord_template_image_text, R.string.discord_status_text)
    val firstButton = entry("button1", R.string.discord_button_first, R.string.discord_buttons)
    val secondButton = entry("button2", R.string.discord_button_second, R.string.discord_buttons)

    val all = listOf(activityType, name, details, state, imageText, firstButton, secondButton)
}
