package io.github.aedev.flow.ui.screens.settings.index

import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.settings.SettingAvailability
import io.github.aedev.flow.ui.components.settings.SettingEntry
import io.github.aedev.flow.ui.components.settings.SettingsDestination

internal object PlaybackGesturesIndex {
    private val page = SettingsDestination.PLAYBACK

    val doubleTapSeek =
        SettingEntry(
            key = "playback.double_tap_seek",
            title = R.string.player_settings_double_tap_seek,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekZoneWidth =
        SettingEntry(
            key = "playback.seek_zone_width",
            title = R.string.player_settings_seek_zone_width,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val controlsShowDelay =
        SettingEntry(
            key = "playback.controls_show_delay",
            title = R.string.player_settings_controls_show_delay,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekIndicator =
        SettingEntry(
            key = "playback.seek_indicator",
            title = R.string.player_settings_seek_indicator,
            summary = R.string.player_settings_seek_indicator_summary,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val brightnessGesture =
        SettingEntry(
            key = "playback.brightness_gesture",
            title = R.string.player_appearance_brightness_gesture_title,
            summary = R.string.player_appearance_brightness_gesture_subtitle,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val rememberBrightness =
        SettingEntry(
            key = "playback.remember_brightness",
            title = R.string.player_appearance_remember_brightness_title,
            summary = R.string.player_appearance_remember_brightness_subtitle,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val volumeGesture =
        SettingEntry(
            key = "playback.volume_gesture",
            title = R.string.player_appearance_volume_gesture_title,
            summary = R.string.player_appearance_volume_gesture_subtitle,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val volumeBoost =
        SettingEntry(
            key = "playback.volume_boost",
            title = R.string.player_appearance_volume_boost_title,
            summary = R.string.player_appearance_volume_boost_subtitle,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val speedSwipe =
        SettingEntry(
            key = "playback.speed_swipe",
            title = R.string.player_settings_speed_swipe,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val holdSpeedSlide =
        SettingEntry(
            key = "playback.hold_speed_slide",
            title = R.string.player_settings_hold_speed_slide,
            summary = R.string.player_settings_hold_speed_slide_summary,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val twoFingerSpeedSwipe =
        SettingEntry(
            key = "playback.two_finger_speed_swipe",
            title = R.string.player_settings_two_finger_speed_swipe,
            summary = R.string.player_settings_two_finger_speed_swipe_summary,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val pinchZoom =
        SettingEntry(
            key = "playback.pinch_zoom",
            title = R.string.settings_pinch_zoom_title,
            keywords = R.string.settings_pinch_zoom_keywords,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val speedSwipeStep =
        SettingEntry(
            key = "playback.speed_swipe_step",
            title = R.string.player_settings_speed_swipe_step,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekGesture =
        SettingEntry(
            key = "playback.seek_gesture",
            title = R.string.player_appearance_seek_gesture_title,
            summary = R.string.player_appearance_seek_gesture_subtitle,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val seekBarDrag =
        SettingEntry(
            key = "playback.seek_bar_drag",
            title = R.string.player_settings_seek_bar_drag_title,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val moreVideosGesture =
        SettingEntry(
            key = "playback.more_videos_gesture",
            title = R.string.player_appearance_more_videos_gesture_title,
            summary = R.string.player_appearance_more_videos_gesture_subtitle,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val chapterSkipGesture =
        SettingEntry(
            key = "playback.chapter_skip_gesture",
            title = R.string.player_appearance_chapter_skip_gesture_title,
            summary = R.string.player_appearance_chapter_skip_gesture_subtitle,
            keywords = R.string.settings_keywords_gestures,
            section = R.string.player_appearance_gestures_header,
            destination = page,
            availability = SettingAvailability.NotOnTv,
        )
    val controlsWhileLoading =
        SettingEntry(
            key = "playback.controls_while_loading",
            title = R.string.player_appearance_controls_while_loading_title,
            summary = R.string.player_appearance_controls_while_loading_subtitle,
            section = R.string.player_appearance_gestures_header,
            destination = page,
        )

    val all =
        listOf(
            doubleTapSeek,
            seekZoneWidth,
            seekIndicator,
            controlsShowDelay,
            brightnessGesture,
            rememberBrightness,
            volumeGesture,
            volumeBoost,
            speedSwipe,
            holdSpeedSlide,
            twoFingerSpeedSwipe,
            pinchZoom,
            speedSwipeStep,
            seekGesture,
            seekBarDrag,
            moreVideosGesture,
            chapterSkipGesture,
            controlsWhileLoading,
        )
}
