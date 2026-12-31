package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingAvailability
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

/** The player's overlay buttons, in Settings › Playback › Player buttons. */
internal object PlaybackButtonsIndex {
    private val page = SettingsDestination.PLAYBACK

    val castButton =
        SettingEntry(
            key = "playback.cast_button",
            title = R.string.player_settings_overlay_cast,
            summary = R.string.player_settings_overlay_cast_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val audioOnlyButton =
        SettingEntry(
            key = "playback.audio_only_button",
            title = R.string.player_settings_overlay_audio_only,
            summary = R.string.player_settings_overlay_audio_only_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val captionsButton =
        SettingEntry(
            key = "playback.captions_button",
            title = R.string.player_settings_overlay_cc,
            summary = R.string.player_settings_overlay_cc_subtitle,
            keywords = R.string.settings_keywords_captions,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val pipButton =
        SettingEntry(
            key = "playback.pip_button",
            title = R.string.player_settings_overlay_pip,
            summary = R.string.player_settings_overlay_pip_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val autoplayButton =
        SettingEntry(
            key = "playback.autoplay_button",
            title = R.string.player_settings_overlay_autoplay,
            summary = R.string.player_settings_overlay_autoplay_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val sleepTimerButton =
        SettingEntry(
            key = "playback.sleep_timer_button",
            title = R.string.player_settings_overlay_sleep_timer,
            summary = R.string.player_settings_overlay_sleep_timer_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val saveFrameButton =
        SettingEntry(
            key = "playback.save_frame_button",
            title = R.string.player_settings_overlay_save_frame,
            summary = R.string.player_settings_overlay_save_frame_subtitle,
            keywords = R.string.settings_keywords_save_frame,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val lockButton =
        SettingEntry(
            key = "playback.lock_button",
            title = R.string.player_settings_overlay_lock_mode,
            summary = R.string.player_settings_overlay_lock_mode_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val speedIndicator =
        SettingEntry(
            key = "playback.speed_indicator",
            title = R.string.player_settings_overlay_speed_indicator,
            summary = R.string.player_settings_overlay_speed_indicator_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val videoDelayButton =
        SettingEntry(
            key = "playback.video_delay_button",
            title = R.string.video_delay_player_button,
            summary = R.string.video_delay_player_button_summary,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val commentsButton =
        SettingEntry(
            key = "playback.comments_button",
            title = R.string.player_settings_overlay_comments,
            summary = R.string.player_settings_overlay_comments_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val fullscreenActionRow =
        SettingEntry(
            key = "playback.fullscreen_action_row",
            title = R.string.player_settings_overlay_fullscreen_actions,
            summary = R.string.player_settings_overlay_fullscreen_actions_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val sponsorBlockButton =
        SettingEntry(
            key = "playback.sponsorblock_button",
            title = R.string.player_settings_overlay_sponsorblock,
            summary = R.string.player_settings_overlay_sponsorblock_subtitle,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val nextPrevButtons =
        SettingEntry(
            key = "playback.next_prev_buttons",
            title = R.string.player_settings_overlay_next_prev,
            summary = R.string.player_settings_overlay_next_prev_subtitle,
            keywords = R.string.settings_keywords_next_prev,
            section = R.string.settings_section_player_buttons,
            destination = page,
        )
    val notificationSeekButtons =
        SettingEntry(
            key = "playback.notification_seek_buttons",
            title = R.string.player_settings_notification_seek,
            summary = R.string.player_settings_notification_seek_subtitle,
            keywords = R.string.settings_keywords_notification_seek,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val videoNotificationButtons =
        SettingEntry(
            key = "playback.video_notification_buttons",
            title = R.string.settings_video_notification_buttons_title,
            keywords = R.string.settings_keywords_notification_buttons,
            section = R.string.settings_section_player_buttons,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )

    val all =
        listOf(
            castButton,
            audioOnlyButton,
            captionsButton,
            pipButton,
            autoplayButton,
            sleepTimerButton,
            saveFrameButton,
            lockButton,
            speedIndicator,
            videoDelayButton,
            commentsButton,
            fullscreenActionRow,
            sponsorBlockButton,
            nextPrevButtons,
            notificationSeekButtons,
            videoNotificationButtons,
        )
}
