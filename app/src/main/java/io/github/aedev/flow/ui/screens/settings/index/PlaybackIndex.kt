package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingAvailability
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object PlaybackIndex {
    private val page = SettingsDestination.PLAYBACK

    val backgroundPlay =
        SettingEntry(
            key = "playback.background_play",
            title = R.string.player_settings_background_play,
            summary = R.string.player_settings_background_play_subtitle,
            section = R.string.playback_header,
            destination = page,
        )
    val keepPlayingAfterSwipe =
        SettingEntry(
            key = "playback.keep_playing_after_swipe",
            title = R.string.player_settings_keep_playing_after_swipe,
            summary = R.string.player_settings_keep_playing_after_swipe_subtitle,
            section = R.string.playback_header,
            destination = page,
        )
    val startPaused =
        SettingEntry(
            key = "playback.start_paused",
            title = R.string.player_settings_start_paused,
            summary = R.string.player_settings_start_paused_subtitle,
            keywords = R.string.settings_keywords_autoplay,
            section = R.string.playback_header,
            destination = page,
        )
    val openFullscreen =
        SettingEntry(
            key = "playback.open_fullscreen",
            title = R.string.player_settings_open_fullscreen,
            summary = R.string.player_settings_open_fullscreen_subtitle,
            section = R.string.playback_header,
            destination = page,
        )
    val tiltFullscreen =
        SettingEntry(
            key = "playback.tilt_fullscreen",
            title = R.string.player_settings_tilt_fullscreen,
            summary = R.string.player_settings_tilt_fullscreen_subtitle,
            keywords = R.string.settings_keywords_tilt_fullscreen,
            section = R.string.playback_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val autoplay =
        SettingEntry(
            key = "playback.autoplay",
            title = R.string.player_settings_autoplay,
            summary = R.string.player_settings_autoplay_subtitle,
            keywords = R.string.settings_keywords_autoplay,
            section = R.string.playback_header,
            destination = page,
        )
    val queueAutoplay =
        SettingEntry(
            key = "playback.queue_autoplay",
            title = R.string.player_settings_queue_autoplay,
            summary = R.string.player_settings_queue_autoplay_subtitle,
            keywords = R.string.settings_keywords_autoplay,
            section = R.string.playback_header,
            destination = page,
        )
    val autoplayCountdown =
        SettingEntry(
            key = "playback.autoplay_countdown",
            title = R.string.player_settings_autoplay_countdown_title,
            keywords = R.string.settings_keywords_autoplay,
            section = R.string.playback_header,
            destination = page,
        )
    val loopAll =
        SettingEntry(
            key = "playback.loop_all",
            title = R.string.global_loop,
            summary = R.string.global_loop_subtitle,
            section = R.string.playback_header,
            destination = page,
        )
    val skipSilence =
        SettingEntry(
            key = "playback.skip_silence",
            title = R.string.player_settings_skip_silence,
            summary = R.string.player_settings_skip_silence_subtitle,
            section = R.string.playback_header,
            destination = page,
        )
    val playDuringCalls =
        SettingEntry(
            key = "playback.play_during_calls",
            title = R.string.player_settings_play_during_calls,
            summary = R.string.player_settings_play_during_calls_subtitle,
            section = R.string.playback_header,
            destination = page,
        )
    val pauseVideoWhenMuted =
        SettingEntry(
            key = "playback.pause_video_when_muted",
            title = R.string.settings_pause_video_muted_title,
            summary = R.string.settings_pause_music_muted_summary,
            section = R.string.playback_header,
            destination = page,
        )
    val resumeRewind =
        SettingEntry(
            key = "playback.resume_rewind",
            title = R.string.settings_resume_rewind_title,
            summary = R.string.settings_resume_rewind_summary,
            section = R.string.playback_header,
            destination = page,
        )
    val resumeRewindMinPause =
        SettingEntry(
            key = "playback.resume_rewind_min_pause",
            title = R.string.settings_resume_rewind_min_pause_title,
            summary = R.string.settings_resume_rewind_min_pause_summary,
            section = R.string.playback_header,
            destination = page,
        )
    val rememberSpeed =
        SettingEntry(
            key = "playback.remember_speed",
            title = R.string.player_settings_remember_speed,
            summary = R.string.player_settings_remember_speed_subtitle,
            section = R.string.settings_section_speed,
            destination = page,
        )
    val musicNormalSpeed =
        SettingEntry(
            key = "playback.music_normal_speed",
            title = R.string.settings_music_normal_speed_title,
            summary = R.string.settings_music_normal_speed_summary,
            section = R.string.settings_section_speed,
            destination = page,
        )
    val speedPerChannel =
        SettingEntry(
            key = "playback.speed_per_channel",
            title = R.string.settings_speed_per_channel_title,
            summary = R.string.settings_speed_per_channel_summary,
            section = R.string.settings_section_speed,
            destination = page,
        )
    val customSpeeds =
        SettingEntry(
            key = "playback.custom_speeds",
            title = R.string.player_settings_custom_speeds_title,
            summary = R.string.player_settings_custom_speeds_subtitle,
            section = R.string.settings_section_speed,
            destination = page,
        )
    val speedPresets =
        SettingEntry(
            key = "playback.speed_presets",
            title = R.string.player_settings_custom_speeds_header,
            section = R.string.settings_section_speed,
            revealVia = "playback.custom_speeds",
            destination = page,
        )
    val speedSlider =
        SettingEntry(
            key = "playback.speed_slider",
            title = R.string.player_settings_speed_slider_title,
            summary = R.string.player_settings_speed_slider_subtitle,
            section = R.string.settings_section_speed,
            destination = page,
        )
    val longPressSpeed =
        SettingEntry(
            key = "playback.long_press_speed",
            title = R.string.player_appearance_long_press_speed_title,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.settings_section_speed,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val normalizeVolume =
        SettingEntry(
            key = "playback.normalize_volume",
            title = R.string.player_settings_normalize_volume,
            summary = R.string.player_settings_normalize_volume_summary,
            section = R.string.eq_settings_section,
            destination = page,
        )
    val stableVolume =
        SettingEntry(
            key = "playback.stable_volume",
            title = R.string.player_settings_stable_volume,
            summary = R.string.player_settings_stable_volume_summary,
            section = R.string.eq_settings_section,
            destination = page,
        )
    val videoDelay =
        SettingEntry(
            key = "playback.video_delay",
            title = R.string.video_delay,
            summary = R.string.video_delay_summary,
            keywords = R.string.settings_keywords_video_delay,
            section = R.string.eq_settings_section,
            destination = page,
        )
    val videoDelayBluetoothOnly =
        SettingEntry(
            key = "playback.video_delay_bluetooth_only",
            title = R.string.video_delay_bluetooth_only,
            summary = R.string.video_delay_bluetooth_summary,
            keywords = R.string.settings_keywords_video_delay,
            section = R.string.eq_settings_section,
            destination = page,
        )
    val videoDelayMenu =
        SettingEntry(
            key = "playback.video_delay_menu",
            title = R.string.video_delay_player_menu,
            summary = R.string.video_delay_player_menu_summary,
            section = R.string.eq_settings_section,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val autoPip =
        SettingEntry(
            key = "playback.auto_pip",
            title = R.string.player_settings_auto_pip_title,
            summary = R.string.player_settings_auto_pip_subtitle,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val pipSeekButtons =
        SettingEntry(
            key = "playback.pip_seek_buttons",
            title = R.string.player_settings_pip_seek,
            summary = R.string.player_settings_pip_seek_subtitle,
            keywords = R.string.settings_keywords_pip_seek,
            section = R.string.settings_section_pip,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val continueWatchingMiniPlayer =
        SettingEntry(
            key = "playback.continue_watching_mini_player",
            title = R.string.player_settings_mini_player_continue_watching_title,
            summary = R.string.player_settings_mini_player_continue_watching_subtitle,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val minimizeToAudioBar =
        SettingEntry(
            key = "playback.minimize_to_audio_bar",
            title = R.string.player_settings_minimize_to_audio_bar_title,
            summary = R.string.player_settings_minimize_to_audio_bar_subtitle,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val audioBarTap =
        SettingEntry(
            key = "playback.audio_bar_tap",
            title = R.string.player_settings_audio_bar_tap_title,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val sheetSpeed =
        SettingEntry(
            key = "playback.player_sheet_speed",
            title = R.string.player_settings_sheet_speed_title,
            keywords = R.string.player_settings_sheet_speed_keywords,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val restoreMusicMiniPlayer =
        SettingEntry(
            key = "playback.restore_music_mini_player",
            title = R.string.content_settings_restored_music_mini_player_title,
            summary = R.string.content_settings_restored_music_mini_player_subtitle,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val openMusicPlayerOnPlay =
        SettingEntry(
            key = "playback.open_music_player_on_play",
            title = R.string.settings_open_music_player_on_play_title,
            summary = R.string.settings_open_music_player_on_play_summary,
            section = R.string.settings_section_pip,
            destination = page,
        )
    val audioLanguage =
        SettingEntry(
            key = "playback.audio_language",
            title = R.string.player_settings_audio_language,
            section = R.string.settings_section_language_captions,
            destination = page,
        )
    val subtitleLanguage =
        SettingEntry(
            key = "playback.subtitle_language",
            title = R.string.player_settings_subtitle_language,
            keywords = R.string.settings_keywords_captions,
            section = R.string.settings_section_language_captions,
            destination = page,
        )
    val autoCaptions =
        SettingEntry(
            key = "playback.auto_captions",
            title = R.string.player_settings_auto_enable_subtitles,
            summary = R.string.player_settings_auto_enable_subtitles_subtitle,
            keywords = R.string.settings_keywords_captions,
            section = R.string.settings_section_language_captions,
            destination = page,
        )
    val relatedVideos =
        SettingEntry(
            key = "playback.related_videos",
            title = R.string.settings_show_related_videos_title,
            summary = R.string.settings_show_related_videos_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val relatedCollections =
        SettingEntry(
            key = "playback.related_collections",
            title = R.string.settings_related_collections_title,
            summary = R.string.settings_related_collections_subtitle,
            keywords = R.string.settings_keywords_related_collections,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val relatedCardStyle =
        SettingEntry(
            key = "playback.related_card_style",
            title = R.string.content_settings_related_card_style_title,
            summary = R.string.content_settings_related_card_style_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val titleLines =
        SettingEntry(
            key = "playback.title_lines",
            title = R.string.content_settings_video_title_lines_title,
            summary = R.string.content_settings_video_title_lines_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val hashtagsAboveTitle =
        SettingEntry(
            key = "playback.hashtags_above_title",
            title = R.string.settings_hashtags_above_title,
            summary = R.string.settings_hashtags_above_title_summary,
            keywords = R.string.settings_keywords_hashtags_above_title,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val watchActions =
        SettingEntry(
            key = "playback.watch_actions",
            title = R.string.settings_watch_actions_title,
            summary = R.string.settings_watch_actions_summary,
            keywords = R.string.settings_keywords_watch_actions,
            section = R.string.settings_section_watch_page,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val comments =
        SettingEntry(
            key = "playback.comments",
            title = R.string.content_settings_comments_enabled_title,
            summary = R.string.content_settings_comments_enabled_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val commentsPreview =
        SettingEntry(
            key = "playback.comments_preview",
            title = R.string.content_settings_comments_preview_title,
            summary = R.string.content_settings_comments_preview_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val commentProfileTap =
        SettingEntry(
            key = "playback.comment_profile_tap",
            title = R.string.settings_comment_profile_tap_title,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val commentGifs =
        SettingEntry(
            key = "playback.comment_gifs",
            title = R.string.content_settings_comment_gifs_title,
            summary = R.string.content_settings_comment_gifs_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val commentGifsWifiOnly =
        SettingEntry(
            key = "playback.comment_gifs_wifi_only",
            title = R.string.content_settings_comment_gifs_wifi_title,
            summary = R.string.content_settings_comment_gifs_wifi_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val liveChat =
        SettingEntry(
            key = "playback.live_chat",
            title = R.string.content_settings_live_chat_enabled_title,
            summary = R.string.content_settings_live_chat_enabled_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val liveChatInBackground =
        SettingEntry(
            key = "playback.live_chat_in_background",
            title = R.string.content_settings_live_chat_background_title,
            summary = R.string.content_settings_live_chat_background_subtitle,
            section = R.string.settings_section_watch_page,
            destination = page,
        )
    val endlessRadio =
        SettingEntry(
            key = "playback.endless_radio",
            title = R.string.music_endless_radio_title,
            summary = R.string.music_endless_radio_desc,
            section = R.string.settings_section_music,
            destination = page,
        )
    val similarMix =
        SettingEntry(
            key = "playback.radio_similar_mix",
            title = R.string.music_radio_similar_mix_title,
            summary = R.string.music_radio_similar_mix_desc,
            section = R.string.settings_section_music,
            destination = page,
        )
    val pauseMusicWhenMuted =
        SettingEntry(
            key = "playback.pause_music_when_muted",
            title = R.string.settings_pause_music_muted_title,
            summary = R.string.settings_pause_music_muted_summary,
            section = R.string.settings_section_music,
            destination = page,
        )
    val musicNormalizeVolume =
        SettingEntry(
            key = "playback.music_normalize_volume",
            title = R.string.music_normalize_volume_title,
            summary = R.string.music_normalize_volume_desc,
            section = R.string.settings_section_music,
            destination = page,
        )
    val musicResume =
        SettingEntry(
            key = "playback.music_resume",
            title = R.string.settings_music_resume_title,
            summary = R.string.settings_music_resume_summary,
            section = R.string.settings_section_music,
            destination = page,
        )
    val resumeFromHeadphones =
        SettingEntry(
            key = "playback.resume_from_headphones",
            title = R.string.settings_resume_from_headphones_title,
            summary = R.string.settings_resume_from_headphones_summary,
            section = R.string.settings_section_music,
            destination = page,
        )
    val musicNotificationButtons =
        SettingEntry(
            key = "playback.music_notification_buttons",
            title = R.string.settings_music_notification_buttons_title,
            keywords = R.string.settings_keywords_notification_buttons,
            section = R.string.settings_section_music,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val musicSpeedSwipe =
        SettingEntry(
            key = "playback.music_speed_swipe",
            title = R.string.settings_music_speed_swipe_title,
            summary = R.string.settings_music_speed_swipe_summary,
            section = R.string.settings_section_music,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val musicVolumeSwipe =
        SettingEntry(
            key = "playback.music_volume_swipe",
            title = R.string.settings_music_volume_swipe_title,
            summary = R.string.settings_music_volume_swipe_summary,
            section = R.string.settings_section_music,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val musicVideoSwitch =
        SettingEntry(
            key = "playback.music_video_switch",
            title = R.string.settings_music_video_switch_title,
            summary = R.string.settings_music_video_switch_summary,
            section = R.string.settings_section_music,
            destination = page,
        )
    val musicVideoQuality =
        SettingEntry(
            key = "playback.music_video_quality",
            title = R.string.settings_music_video_quality_title,
            summary = R.string.settings_music_video_quality_summary,
            section = R.string.settings_section_music,
            revealVia = "playback.music_video_switch",
            destination = page,
        )
    val lockScreenPlayer =
        SettingEntry(
            key = "playback.lock_screen_player",
            title = R.string.settings_lock_screen_player_title,
            summary = R.string.settings_lock_screen_player_summary,
            section = R.string.settings_section_music,
            destination = page,
            keywords = R.string.settings_keywords_lock_screen_player,
            availability = SettingAvailability.NotOnTv,
        )

    val all =
        listOf(
            backgroundPlay,
            keepPlayingAfterSwipe,
            startPaused,
            openFullscreen,
            tiltFullscreen,
            autoplay,
            queueAutoplay,
            autoplayCountdown,
            loopAll,
            skipSilence,
            playDuringCalls,
            pauseVideoWhenMuted,
            resumeRewind,
            resumeRewindMinPause,
            normalizeVolume,
            stableVolume,
            videoDelay,
            videoDelayBluetoothOnly,
            videoDelayMenu,
            rememberSpeed,
            musicNormalSpeed,
            speedPerChannel,
            customSpeeds,
            speedPresets,
            speedSlider,
            longPressSpeed,
        ) +
            PlaybackGesturesIndex.all +
            PlaybackButtonsIndex.all +
            listOf(
                autoPip,
                pipSeekButtons,
                continueWatchingMiniPlayer,
                minimizeToAudioBar,
                audioBarTap,
                sheetSpeed,
                restoreMusicMiniPlayer,
                openMusicPlayerOnPlay,
                audioLanguage,
                subtitleLanguage,
                autoCaptions,
                relatedVideos,
                relatedCollections,
                relatedCardStyle,
                titleLines,
                hashtagsAboveTitle,
                watchActions,
                comments,
                commentsPreview,
                commentProfileTap,
                commentGifs,
                commentGifsWifiOnly,
                liveChat,
                liveChatInBackground,
            ) +
            PlaybackShortsIndex.all +
            listOf(
                endlessRadio,
                similarMix,
                pauseMusicWhenMuted,
                musicNormalizeVolume,
            ) +
            PlaybackCrossfadeIndex.all +
            listOf(
                musicResume,
                resumeFromHeadphones,
                musicNotificationButtons,
                musicSpeedSwipe,
                musicVolumeSwipe,
                musicVideoSwitch,
                musicVideoQuality,
                lockScreenPlayer,
            ) +
            PlaybackLyricsIndex.all
}
