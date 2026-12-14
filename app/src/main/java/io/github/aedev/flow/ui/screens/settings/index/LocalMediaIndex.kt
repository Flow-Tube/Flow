package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object LocalMediaIndex {
    private val page = SettingsDestination.LOCAL_MEDIA

    private fun entry(
        key: String,
        title: Int,
        summary: Int? = null,
    ) = SettingEntry(
        key = "local_media.$key",
        title = title,
        summary = summary,
        section = R.string.settings_local_media_title,
        keywords = R.string.settings_local_media_keywords,
        destination = page,
    )

    val showVideos = entry("show_videos", R.string.local_setting_show_videos)
    val showMusic = entry("show_music", R.string.local_setting_show_music)
    val continueWatching =
        entry("continue_watching", R.string.local_setting_continue_watching, R.string.local_setting_continue_watching_desc)
    val hideAppAudio = entry("hide_app_audio", R.string.local_setting_hide_app_audio, R.string.local_setting_hide_app_audio_desc)
    val minAudio = entry("min_audio", R.string.local_setting_min_audio)
    val folders = entry("folders", R.string.local_setting_folders, R.string.local_setting_folders_desc)
    val hiddenFiles = entry("hidden_files", R.string.local_setting_hidden_files)

    val all = listOf(showVideos, showMusic, continueWatching, hideAppAudio, minAudio, folders, hiddenFiles)
}
