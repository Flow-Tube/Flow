package io.github.aedev.flow.ui.screens.settings.playback

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerRelatedCardStyle
import io.github.aedev.flow.data.local.SeekIndicatorStyle
import io.github.aedev.flow.data.local.SpeedSwipeSide
import io.github.aedev.flow.service.SessionLyricDelay
import io.github.aedev.flow.ui.components.equalizer.equalizerSummary
import io.github.aedev.flow.ui.components.settings.SettingsDestination
import io.github.aedev.flow.ui.components.settings.SettingsListScope
import io.github.aedev.flow.ui.components.settings.SettingsTarget
import io.github.aedev.flow.ui.components.settings.SettingsToggleGroupRow
import io.github.aedev.flow.ui.components.settings.choice
import io.github.aedev.flow.ui.components.settings.isNew
import io.github.aedev.flow.ui.components.settings.nav
import io.github.aedev.flow.ui.components.settings.slider
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.settings.toggleGroup
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowSwitchRow
import io.github.aedev.flow.ui.components.shared.FlowToggleOption
import io.github.aedev.flow.ui.components.shorts.shortsModeLabel
import io.github.aedev.flow.ui.screens.settings.index.DestinationIndex
import io.github.aedev.flow.ui.screens.settings.index.PlaybackButtonsIndex
import io.github.aedev.flow.ui.screens.settings.index.PlaybackCrossfadeIndex
import io.github.aedev.flow.ui.screens.settings.index.PlaybackGesturesIndex
import io.github.aedev.flow.ui.screens.settings.index.PlaybackIndex
import io.github.aedev.flow.ui.screens.settings.index.PlaybackLyricsIndex
import io.github.aedev.flow.ui.screens.settings.index.PlaybackShortsIndex
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val UNLIMITED_TITLE_LINES = 0
private const val MS_PER_SECOND = 1000f

internal fun SettingsListScope.playbackSections(
    viewModel: PlaybackSettingsViewModel,
    state: PlaybackStructure,
    openDialog: (PlaybackDialog) -> Unit,
    onNavigate: (SettingsTarget) -> Unit,
    onAllowBackground: () -> Unit,
) {
    group(key = "playback.general", header = R.string.playback_header) {
        switch(PlaybackIndex.backgroundPlay, viewModel.backgroundPlay, viewModel::setBackgroundPlay)
        switch(PlaybackIndex.keepPlayingAfterSwipe, viewModel.keepPlayingAfterSwipe, viewModel::setKeepPlayingAfterSwipe)
        if (state.backgroundRestricted) {
            row("playback.background_restricted") { shape ->
                FlowNavRow(
                    title = stringResource(R.string.playback_background_restricted_title),
                    supportingText = stringResource(R.string.playback_background_restricted_subtitle),
                    leadingIcon = Icons.Outlined.BatteryAlert,
                    showChevron = false,
                    shape = shape,
                    onClick = onAllowBackground,
                )
            }
        }
        switch(PlaybackIndex.startPaused, viewModel.startPaused, viewModel::setStartPaused)
        switch(PlaybackIndex.openFullscreen, viewModel.openFullscreen, viewModel::setOpenFullscreen)
        switch(PlaybackIndex.tiltFullscreen, viewModel.tiltFullscreen, viewModel::setTiltFullscreen)
        switch(PlaybackIndex.autoplay, viewModel.autoplay, viewModel::setAutoplay, enabled = !state.loopAll)
        switch(PlaybackIndex.queueAutoplay, viewModel.queueAutoplay, viewModel::setQueueAutoplay, enabled = !state.loopAll)
        choice(PlaybackIndex.autoplayCountdown, onClick = { openDialog(PlaybackDialog.AUTOPLAY_COUNTDOWN) }) {
            val seconds by viewModel.autoplayCountdown.collectAsStateWithLifecycle()
            countdownLabel(seconds)
        }
        switch(PlaybackIndex.loopAll, viewModel.loopAll, viewModel::setLoopAll)
        switch(PlaybackIndex.skipSilence, viewModel.skipSilence, viewModel::setSkipSilence)
        switch(PlaybackIndex.playDuringCalls, viewModel.playDuringCalls, viewModel::setPlayDuringCalls)
        switch(PlaybackIndex.pauseVideoWhenMuted, viewModel.pauseVideoWhenMuted, viewModel::setPauseVideoWhenMuted)
        slider(
            entry = PlaybackIndex.resumeRewind,
            value = state.resumeRewindSeconds.toFloat(),
            onValueCommitted = { viewModel.setResumeRewindSeconds(it.roundToInt()) },
            valueRange = 0f..PlaybackSettingsViewModel.RESUME_REWIND_MAX_SECONDS.toFloat(),
            steps = PlaybackSettingsViewModel.RESUME_REWIND_MAX_SECONDS / PlaybackSettingsViewModel.RESUME_REWIND_STEP_SECONDS - 1,
            valueLabel = { doubleTapSeekLabel(it.roundToInt()) },
        )
        slider(
            entry = PlaybackIndex.resumeRewindMinPause,
            value = state.resumeRewindMinPauseSeconds.toFloat(),
            onValueCommitted = { viewModel.setResumeRewindMinPauseSeconds(it.roundToInt()) },
            valueRange = 0f..PlaybackSettingsViewModel.RESUME_REWIND_MAX_PAUSE_SECONDS.toFloat(),
            steps =
                PlaybackSettingsViewModel.RESUME_REWIND_MAX_PAUSE_SECONDS / PlaybackSettingsViewModel.RESUME_REWIND_PAUSE_STEP_SECONDS - 1,
            valueLabel = { resumeRewindPauseLabel(it.roundToInt()) },
            enabled = state.resumeRewindSeconds > 0,
        )
    }
    group(key = "playback.sound", header = R.string.eq_settings_section) {
        nav(
            DestinationIndex.entry(SettingsDestination.EQUALIZER),
            onClick = { onNavigate(SettingsTarget(SettingsDestination.EQUALIZER)) },
            valueText = { equalizerSummary() },
        )
        switch(PlaybackIndex.normalizeVolume, viewModel.normalizeVolume, viewModel::setNormalizeVolume)
        switch(PlaybackIndex.stableVolume, viewModel.stableVolume, viewModel::setStableVolume)
        choice(PlaybackIndex.videoDelay, onClick = { openDialog(PlaybackDialog.VIDEO_DELAY) }) {
            val delayMs by viewModel.videoDelayMs.collectAsStateWithLifecycle()
            stringResource(R.string.settings_milliseconds_value, delayMs.toString())
        }
        switch(PlaybackIndex.videoDelayBluetoothOnly, viewModel.videoDelayBluetoothOnly, viewModel::setVideoDelayBluetoothOnly)
        switch(PlaybackIndex.videoDelayMenu, viewModel.videoDelayMenu, viewModel::setVideoDelayMenu)
    }
    group(key = "playback.speed", header = R.string.settings_section_speed) {
        switch(PlaybackIndex.rememberSpeed, viewModel.rememberSpeed, viewModel::setRememberSpeed)
        switch(PlaybackIndex.musicNormalSpeed, viewModel.musicNormalSpeed, viewModel::setMusicNormalSpeed)
        switch(PlaybackIndex.speedPerChannel, viewModel.speedPerChannel, viewModel::setSpeedPerChannel)
        switch(PlaybackIndex.customSpeeds, viewModel.customSpeeds, viewModel::setCustomSpeeds)
        if (state.customSpeeds) {
            row(PlaybackIndex.speedPresets.key) { shape -> SpeedPresetEditor(viewModel = viewModel, shape = shape) }
        }
        switch(PlaybackIndex.speedSlider, viewModel.speedSlider, viewModel::setSpeedSlider)
        choice(PlaybackIndex.longPressSpeed, onClick = { openDialog(PlaybackDialog.LONG_PRESS_SPEED) }) {
            val speed by viewModel.longPressSpeed.collectAsStateWithLifecycle()
            longPressSpeedLabel(speed)
        }
    }
    group(key = "playback.gestures", header = R.string.player_appearance_gestures_header) {
        choice(PlaybackGesturesIndex.doubleTapSeek, onClick = { openDialog(PlaybackDialog.DOUBLE_TAP_SEEK) }) {
            val seconds by viewModel.doubleTapSeek.collectAsStateWithLifecycle()
            if (seconds <= 0) {
                stringResource(R.string.player_settings_double_tap_seek_off)
            } else {
                pluralStringResource(R.plurals.player_settings_double_tap_seek_subtitle, seconds, seconds)
            }
        }
        if (state.doubleTapSeek) {
            choice(PlaybackGesturesIndex.seekZoneWidth, onClick = { openDialog(PlaybackDialog.SEEK_ZONE_WIDTH) }) {
                val zone by viewModel.seekZone.collectAsStateWithLifecycle()
                stringResource(zone.labelRes())
            }
            entryRow(PlaybackGesturesIndex.seekIndicator) { shape ->
                val selected by viewModel.seekIndicatorStyle.collectAsStateWithLifecycle()
                SettingsToggleGroupRow(
                    title = stringResource(PlaybackGesturesIndex.seekIndicator.title),
                    summary = stringResource(R.string.player_settings_seek_indicator_summary),
                    options =
                        listOf(
                            FlowToggleOption(SeekIndicatorStyle.DOME, stringResource(R.string.player_settings_seek_indicator_dome)),
                            FlowToggleOption(SeekIndicatorStyle.PILL, stringResource(R.string.player_settings_seek_indicator_pill)),
                        ),
                    selected = selected,
                    onSelected = viewModel::setSeekIndicatorStyle,
                    shape = shape,
                    titleBadge = PlaybackGesturesIndex.seekIndicator.isNew(),
                )
            }
        }
        choice(PlaybackGesturesIndex.controlsShowDelay, onClick = { openDialog(PlaybackDialog.CONTROLS_SHOW_DELAY) }) {
            val delay by viewModel.controlsShowDelay.collectAsStateWithLifecycle()
            controlsShowDelayLabel(delay)
        }
        switch(
            PlaybackGesturesIndex.brightnessGesture,
            viewModel.brightnessGesture,
            viewModel::setBrightnessGesture,
            enabled = state.speedSwipeSide != SpeedSwipeSide.LEFT,
        )
        switch(PlaybackGesturesIndex.rememberBrightness, viewModel.rememberBrightness, viewModel::setRememberBrightness)
        switch(
            PlaybackGesturesIndex.volumeGesture,
            viewModel.volumeGesture,
            viewModel::setVolumeGesture,
            enabled = state.speedSwipeSide != SpeedSwipeSide.RIGHT,
        )
        switch(PlaybackGesturesIndex.volumeBoost, viewModel.volumeBoost, viewModel::setVolumeBoost)
        choice(PlaybackGesturesIndex.speedSwipe, onClick = { openDialog(PlaybackDialog.SPEED_SWIPE_SIDE) }) {
            speedSwipeSideLabel(state.speedSwipeSide)
        }
        switch(
            PlaybackGesturesIndex.holdSpeedSlide,
            viewModel.holdSpeedSlide,
            viewModel::setHoldSpeedSlide,
            enabled = state.holdSpeedOn,
        )
        switch(PlaybackGesturesIndex.twoFingerSpeedSwipe, viewModel.twoFingerSpeedSwipe, viewModel::setTwoFingerSpeedSwipe)
        choice(PlaybackGesturesIndex.pinchZoom, onClick = { openDialog(PlaybackDialog.PINCH_ZOOM) }) {
            val mode by viewModel.pinchZoomMode.collectAsStateWithLifecycle()
            pinchZoomModeLabel(mode)
        }
        val holdSlides = state.holdSpeedOn && state.holdSpeedSlide
        if (state.speedSwipeSide != SpeedSwipeSide.OFF || state.twoFingerSpeedSwipe || state.musicSpeedSwipe || holdSlides) {
            choice(PlaybackGesturesIndex.speedSwipeStep, onClick = { openDialog(PlaybackDialog.SPEED_SWIPE_STEP) }) {
                val step by viewModel.speedSwipeStep.collectAsStateWithLifecycle()
                speedSwipeStepLabel(step)
            }
        }
        switch(PlaybackGesturesIndex.seekGesture, viewModel.seekGesture, viewModel::setSeekGesture)
        choice(PlaybackGesturesIndex.seekBarDrag, onClick = { openDialog(PlaybackDialog.SEEK_BAR_DRAG) }) {
            val drag by viewModel.seekBarDrag.collectAsStateWithLifecycle()
            seekBarDragLabel(drag)
        }
        switch(PlaybackGesturesIndex.moreVideosGesture, viewModel.moreVideosGesture, viewModel::setMoreVideosGesture)
        switch(PlaybackGesturesIndex.chapterSkipGesture, viewModel.chapterSkipGesture, viewModel::setChapterSkipGesture)
        switch(PlaybackGesturesIndex.controlsWhileLoading, viewModel.controlsWhileLoading, viewModel::setControlsWhileLoading)
    }
    group(key = "playback.buttons", header = R.string.settings_section_player_buttons) {
        switch(PlaybackButtonsIndex.castButton, viewModel.castButton, viewModel::setCastButton)
        switch(PlaybackButtonsIndex.audioOnlyButton, viewModel.audioOnlyButton, viewModel::setAudioOnlyButton)
        switch(PlaybackButtonsIndex.captionsButton, viewModel.captionsButton, viewModel::setCaptionsButton)
        switch(PlaybackButtonsIndex.pipButton, viewModel.pipButton, viewModel::setPipButton)
        switch(PlaybackButtonsIndex.autoplayButton, viewModel.autoplayButton, viewModel::setAutoplayButton)
        switch(PlaybackButtonsIndex.sleepTimerButton, viewModel.sleepTimerButton, viewModel::setSleepTimerButton)
        switch(PlaybackButtonsIndex.saveFrameButton, viewModel.saveFrameButton, viewModel::setSaveFrameButton)
        switch(PlaybackButtonsIndex.lockButton, viewModel.lockButton, viewModel::setLockButton)
        switch(PlaybackButtonsIndex.speedIndicator, viewModel.speedIndicator, viewModel::setSpeedIndicator)
        switch(PlaybackButtonsIndex.videoDelayButton, viewModel.videoDelayButton, viewModel::setVideoDelayButton)
        switch(PlaybackButtonsIndex.commentsButton, viewModel.commentsButton, viewModel::setCommentsButton)
        switch(PlaybackButtonsIndex.fullscreenActionRow, viewModel.fullscreenActionRow, viewModel::setFullscreenActionRow)
        switch(PlaybackButtonsIndex.sponsorBlockButton, viewModel.sponsorBlockButton, viewModel::setSponsorBlockButton)
        switch(PlaybackButtonsIndex.nextPrevButtons, viewModel.nextPrevButtons, viewModel::setNextPrevButtons)
        switch(PlaybackButtonsIndex.notificationSeekButtons, viewModel.notificationSeekButtons, viewModel::setNotificationSeekButtons)
        choice(PlaybackButtonsIndex.videoNotificationButtons, onClick = { openDialog(PlaybackDialog.VIDEO_NOTIFICATION_BUTTONS) }) {
            val buttons by viewModel.videoNotificationButtons.collectAsStateWithLifecycle()
            notificationButtonsLabel(buttons)
        }
    }
    group(key = "playback.pip", header = R.string.settings_section_pip) {
        switch(PlaybackIndex.autoPip, viewModel.autoPip, viewModel::setAutoPip)
        switch(PlaybackIndex.pipSeekButtons, viewModel.pipSeekButtons, viewModel::setPipSeekButtons)
        switch(PlaybackIndex.continueWatchingMiniPlayer, viewModel.continueWatchingMiniPlayer, viewModel::setContinueWatchingMiniPlayer)
        switch(PlaybackIndex.minimizeToAudioBar, viewModel.minimizeToAudioBar, viewModel::setMinimizeToAudioBar)
        choice(PlaybackIndex.audioBarTap, onClick = { openDialog(PlaybackDialog.AUDIO_BAR_TAP) }) {
            val tap by viewModel.audioBarTap.collectAsStateWithLifecycle()
            audioBarTapLabel(tap)
        }
        choice(PlaybackIndex.sheetSpeed, onClick = { openDialog(PlaybackDialog.SHEET_SPEED) }) {
            val speed by viewModel.sheetSpeed.collectAsStateWithLifecycle()
            sheetSpeedLabel(speed)
        }
        switch(PlaybackIndex.restoreMusicMiniPlayer, viewModel.restoreMusicMiniPlayer, viewModel::setRestoreMusicMiniPlayer)
        switch(PlaybackIndex.openMusicPlayerOnPlay, viewModel.openMusicPlayerOnPlay, viewModel::setOpenMusicPlayerOnPlay)
    }
    group(key = "playback.languages", header = R.string.settings_section_language_captions) {
        choice(PlaybackIndex.audioLanguage, onClick = { openDialog(PlaybackDialog.AUDIO_LANGUAGE) }) {
            val code by viewModel.audioLanguage.collectAsStateWithLifecycle()
            audioLanguageLabel(code)
        }
        choice(PlaybackIndex.subtitleLanguage, onClick = { openDialog(PlaybackDialog.SUBTITLE_LANGUAGE) }) {
            val code by viewModel.subtitleLanguage.collectAsStateWithLifecycle()
            subtitleLanguageLabel(code)
        }
        switch(PlaybackIndex.autoCaptions, viewModel.autoCaptions, viewModel::setAutoCaptions)
    }
    watchPageSection(viewModel, state, openDialog)
    shortsPlayerSection(viewModel, state, openDialog)
    group(key = "playback.music", header = R.string.settings_section_music) {
        switch(PlaybackIndex.endlessRadio, viewModel.endlessRadio, viewModel::setEndlessRadio)
        switch(PlaybackIndex.similarMix, viewModel.similarMix, viewModel::setSimilarMix)
        switch(PlaybackIndex.pauseMusicWhenMuted, viewModel.pauseMusicWhenMuted, viewModel::setPauseMusicWhenMuted)
        switch(PlaybackIndex.musicNormalizeVolume, viewModel.musicNormalizeVolume, viewModel::setMusicNormalizeVolume)
        switch(PlaybackCrossfadeIndex.crossfade, viewModel.crossfadeEnabled, viewModel::setCrossfadeEnabled)
        if (state.crossfadeEnabled) {
            choice(PlaybackCrossfadeIndex.crossfadeDuration, onClick = { openDialog(PlaybackDialog.CROSSFADE_DURATION) }) {
                val ms by viewModel.crossfadeMs.collectAsStateWithLifecycle()
                crossfadeDurationLabel(ms.toLong())
            }
            switch(PlaybackCrossfadeIndex.crossfadeOnAutoAdvance, viewModel.crossfadeOnAutoAdvance, viewModel::setCrossfadeOnAutoAdvance)
            switch(PlaybackCrossfadeIndex.crossfadeOnManualSkip, viewModel.crossfadeOnManualSkip, viewModel::setCrossfadeOnManualSkip)
            switch(PlaybackCrossfadeIndex.crossfadeKeepAlbums, viewModel.crossfadeKeepAlbums, viewModel::setCrossfadeKeepAlbums)
            choice(PlaybackCrossfadeIndex.crossfadeCurve, onClick = { openDialog(PlaybackDialog.CROSSFADE_CURVE) }) {
                val curve by viewModel.crossfadeCurve.collectAsStateWithLifecycle()
                crossfadeCurveLabel(curve)
            }
        }
        choice(
            PlaybackCrossfadeIndex.trackGap,
            enabled = !state.crossfadeEnabled,
            onClick = { openDialog(PlaybackDialog.TRACK_GAP) },
        ) {
            if (state.crossfadeEnabled) {
                stringResource(R.string.settings_track_gap_crossfade_on)
            } else {
                val ms by viewModel.trackGapMs.collectAsStateWithLifecycle()
                trackGapLabel(ms.toLong())
            }
        }
        if (state.trackGapOn && !state.crossfadeEnabled) {
            switch(PlaybackCrossfadeIndex.trackGapKeepAlbums, viewModel.trackGapKeepAlbums, viewModel::setTrackGapKeepAlbums)
        }
        switch(PlaybackCrossfadeIndex.pauseFade, viewModel.pauseFadeEnabled, viewModel::setPauseFadeEnabled)
        if (state.pauseFadeEnabled) {
            choice(PlaybackCrossfadeIndex.pauseFadeDuration, onClick = { openDialog(PlaybackDialog.PAUSE_FADE_DURATION) }) {
                val ms by viewModel.pauseFadeMs.collectAsStateWithLifecycle()
                pauseFadeDurationLabel(ms.toLong())
            }
        }
        switch(PlaybackCrossfadeIndex.seekCrossfade, viewModel.seekCrossfadeEnabled, viewModel::setSeekCrossfadeEnabled)
        if (state.seekCrossfadeEnabled) {
            choice(PlaybackCrossfadeIndex.seekCrossfadeDuration, onClick = { openDialog(PlaybackDialog.SEEK_CROSSFADE_DURATION) }) {
                val ms by viewModel.seekCrossfadeMs.collectAsStateWithLifecycle()
                pauseFadeDurationLabel(ms.toLong())
            }
        }
        switch(PlaybackIndex.musicResume, viewModel.musicResume, viewModel::setMusicResume)
        switch(PlaybackIndex.resumeFromHeadphones, viewModel.resumeFromHeadphones, viewModel::setResumeFromHeadphones)
        choice(PlaybackIndex.musicNotificationButtons, onClick = { openDialog(PlaybackDialog.MUSIC_NOTIFICATION_BUTTONS) }) {
            val buttons by viewModel.musicNotificationButtons.collectAsStateWithLifecycle()
            notificationButtonsLabel(buttons)
        }
        switch(PlaybackIndex.musicSpeedSwipe, viewModel.musicSpeedSwipe, viewModel::setMusicSpeedSwipe)
        switch(PlaybackIndex.musicVolumeSwipe, viewModel.musicVolumeSwipe, viewModel::setMusicVolumeSwipe)
        switch(PlaybackIndex.musicVideoSwitch, viewModel.musicVideoSwitch, viewModel::setMusicVideoSwitch)
        if (state.musicVideoSwitch) {
            choice(PlaybackIndex.musicVideoQuality, onClick = { openDialog(PlaybackDialog.MUSIC_VIDEO_QUALITY) }) {
                val quality by viewModel.musicVideoQuality.collectAsStateWithLifecycle()
                musicVideoQualityLabel(quality)
            }
        }
        entryRow(PlaybackIndex.lockScreenPlayer) { shape ->
            LockScreenPlayerSwitch(viewModel.lockScreenPlayer, viewModel::setLockScreenPlayer, shape)
        }
        switch(PlaybackLyricsIndex.lyricsOnLockScreen, viewModel.lyricsOnLockScreen, viewModel::setLyricsOnLockScreen)
        if (state.lyricsOnLockScreen) {
            slider(
                entry = PlaybackLyricsIndex.lyricsOnLockScreenTiming,
                value = state.lyricsOnLockScreenDelayMs.toFloat(),
                onValueCommitted = { viewModel.setLyricsOnLockScreenDelayMs(SessionLyricDelay.snap(it)) },
                valueRange = -SessionLyricDelay.MAX_MS.toFloat()..SessionLyricDelay.MAX_MS.toFloat(),
                steps = 2 * SessionLyricDelay.MAX_MS / SessionLyricDelay.STEP_MS - 1,
                valueLabel = { lyricsTimingLabel(SessionLyricDelay.snap(it)) },
                centered = true,
            )
        }
        switch(PlaybackLyricsIndex.lyricsInMiniPlayer, viewModel.lyricsInMiniPlayer, viewModel::setLyricsInMiniPlayer)
        switch(PlaybackLyricsIndex.lyricsSponsorBlockTiming, viewModel.lyricsSponsorBlockTiming, viewModel::setLyricsSponsorBlockTiming)
        switch(PlaybackLyricsIndex.lyricsOnDemand, viewModel.lyricsOnDemand, viewModel::setLyricsOnDemand)
        choice(PlaybackLyricsIndex.lyricsProviders, onClick = { openDialog(PlaybackDialog.LYRICS) }) {
            val providers by viewModel.lyricsProviders.collectAsStateWithLifecycle()
            pluralStringResource(
                R.plurals.lyrics_providers_enabled,
                providers.size,
                providers.count { it.enabled },
                providers.size,
            )
        }
    }
    group(key = "playback.advanced", header = R.string.settings_section_advanced) {
        nav(DestinationIndex.entry(SettingsDestination.BUFFER), onClick = { onNavigate(SettingsTarget(SettingsDestination.BUFFER)) })
    }
}

private fun SettingsListScope.watchPageSection(
    viewModel: PlaybackSettingsViewModel,
    state: PlaybackStructure,
    openDialog: (PlaybackDialog) -> Unit,
) = group(key = "playback.watch_page", header = R.string.settings_section_watch_page) {
    switch(PlaybackIndex.relatedVideos, viewModel.relatedVideos, viewModel::setRelatedVideos)
    switch(PlaybackIndex.relatedCollections, viewModel.relatedCollections, viewModel::setRelatedCollections)
    row(PlaybackIndex.relatedCardStyle.key) { shape ->
        val selected by viewModel.relatedCardStyle.collectAsStateWithLifecycle()
        SettingsToggleGroupRow(
            title = stringResource(PlaybackIndex.relatedCardStyle.title),
            summary = stringResource(R.string.content_settings_related_card_style_subtitle),
            options =
                listOf(
                    FlowToggleOption(PlayerRelatedCardStyle.COMPACT, stringResource(R.string.content_settings_related_card_compact)),
                    FlowToggleOption(PlayerRelatedCardStyle.FULL_WIDTH, stringResource(R.string.content_settings_related_card_full_width)),
                ),
            selected = selected,
            onSelected = viewModel::setRelatedCardStyle,
            shape = shape,
        )
    }
    row(PlaybackIndex.titleLines.key) { shape ->
        val selected by viewModel.titleLines.collectAsStateWithLifecycle()
        SettingsToggleGroupRow(
            title = stringResource(PlaybackIndex.titleLines.title),
            summary = stringResource(R.string.content_settings_video_title_lines_subtitle),
            options =
                listOf(
                    FlowToggleOption(1, stringResource(R.string.content_settings_title_lines_1)),
                    FlowToggleOption(2, stringResource(R.string.content_settings_title_lines_2)),
                    FlowToggleOption(3, stringResource(R.string.content_settings_title_lines_3)),
                    FlowToggleOption(UNLIMITED_TITLE_LINES, stringResource(R.string.content_settings_title_lines_unlimited)),
                ),
            selected = selected,
            onSelected = viewModel::setTitleLines,
            shape = shape,
        )
    }
    switch(PlaybackIndex.hashtagsAboveTitle, viewModel.hashtagsAboveTitle, viewModel::setHashtagsAboveTitle)
    choice(PlaybackIndex.watchActions, onClick = { openDialog(PlaybackDialog.WATCH_ACTIONS) }) {
        val actions by viewModel.watchActions.collectAsStateWithLifecycle()
        val names = actions.filter { it.visible }.map { stringResource(it.action.label) }
        names.joinToString().ifEmpty { stringResource(R.string.settings_watch_actions_all_hidden) }
    }
    switch(PlaybackIndex.comments, viewModel.comments, viewModel::setComments)
    switch(PlaybackIndex.commentsPreview, viewModel.commentsPreview, viewModel::setCommentsPreview, enabled = state.comments)
    choice(
        PlaybackIndex.commentProfileTap,
        onClick = { openDialog(PlaybackDialog.COMMENT_PROFILE_TAP) },
        enabled = state.comments,
    ) {
        val tap by viewModel.commentProfileTap.collectAsStateWithLifecycle()
        commentProfileTapLabel(tap)
    }
    switch(PlaybackIndex.commentGifs, viewModel.commentGifs, viewModel::setCommentGifs, enabled = state.comments)
    switch(
        PlaybackIndex.commentGifsWifiOnly,
        viewModel.commentGifsWifiOnly,
        viewModel::setCommentGifsWifiOnly,
        enabled = state.comments && state.commentGifs,
    )
    switch(PlaybackIndex.liveChat, viewModel.liveChat, viewModel::setLiveChat)
    switch(
        PlaybackIndex.liveChatInBackground,
        viewModel.liveChatInBackground,
        viewModel::setLiveChatInBackground,
        enabled = state.liveChat,
    )
}

private fun SettingsListScope.shortsPlayerSection(
    viewModel: PlaybackSettingsViewModel,
    state: PlaybackStructure,
    openDialog: (PlaybackDialog) -> Unit,
) = group(key = "playback.shorts", header = R.string.settings_section_shorts_player) {
    row(PlaybackShortsIndex.disableShortsPlayer.key) { shape ->
        FlowSwitchRow(
            title = stringResource(PlaybackShortsIndex.disableShortsPlayer.title),
            supportingText = stringResource(R.string.content_settings_disable_shorts_player_subtitle),
            checked = state.disableShortsPlayer || !state.shortsContent,
            onCheckedChange = viewModel::setDisableShortsPlayer,
            enabled = state.shortsContent,
            shape = shape,
        )
    }
    switch(
        PlaybackShortsIndex.shortsPlayerPrompt,
        viewModel.shortsPlayerPrompt,
        viewModel::setShortsPlayerPrompt,
        enabled = state.shortsContent && !state.disableShortsPlayer,
    )
    choice(PlaybackShortsIndex.shortsPlaybackMode, onClick = { openDialog(PlaybackDialog.SHORTS_MODE) }) {
        val mode by viewModel.shortsPlaybackMode.collectAsStateWithLifecycle()
        val seconds by viewModel.shortsAutoScrollSeconds.collectAsStateWithLifecycle()
        shortsModeLabel(mode, seconds)
    }
    switch(PlaybackShortsIndex.shortsBackgroundPlay, viewModel.shortsBackgroundPlay, viewModel::setShortsBackgroundPlay)
    switch(PlaybackShortsIndex.shortsPip, viewModel.shortsPip, viewModel::setShortsPip)
    switch(PlaybackShortsIndex.shortsContinueIntoFeed, viewModel.shortsContinueIntoFeed, viewModel::setShortsContinueIntoFeed)
}

@Composable
private fun lyricsTimingLabel(delayMs: Int): String {
    val seconds = String.format(Locale.getDefault(), "%.1f", abs(delayMs) / MS_PER_SECOND)
    return when {
        delayMs < 0 -> stringResource(R.string.lyrics_timing_earlier, seconds)
        delayMs > 0 -> stringResource(R.string.lyrics_timing_later, seconds)
        else -> stringResource(R.string.lyrics_timing_on_time)
    }
}
