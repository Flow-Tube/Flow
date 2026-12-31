package io.github.aedev.flow.ui.screens.settings.playback

import android.content.Context
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.local.AudioBarTap
import io.github.aedev.flow.data.local.CommentProfileTap
import io.github.aedev.flow.data.local.ControlsShowDelay
import io.github.aedev.flow.data.local.CrossfadeCurve
import io.github.aedev.flow.data.local.DEFAULT_BACKGROUND_PLAY_ENABLED
import io.github.aedev.flow.data.local.DEFAULT_CROSSFADE_MS
import io.github.aedev.flow.data.local.DEFAULT_KEEP_PLAYING_AFTER_SWIPE
import io.github.aedev.flow.data.local.DEFAULT_MUSIC_LOUDNESS_NORMALIZATION
import io.github.aedev.flow.data.local.DEFAULT_PAUSE_FADE_MS
import io.github.aedev.flow.data.local.DEFAULT_SEEK_CROSSFADE_MS
import io.github.aedev.flow.data.local.DEFAULT_SPEED_SWIPE_STEP
import io.github.aedev.flow.data.local.DEFAULT_VIDEO_STABLE_VOLUME
import io.github.aedev.flow.data.local.DEFAULT_VIDEO_VOLUME_NORMALIZATION
import io.github.aedev.flow.data.local.DoubleTapSeekZone
import io.github.aedev.flow.data.local.NotificationButtonPair
import io.github.aedev.flow.data.local.PinchZoomMode
import io.github.aedev.flow.data.local.PlayerOverlayPreferences
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlayerRelatedCardStyle
import io.github.aedev.flow.data.local.PlayerSheetSpeed
import io.github.aedev.flow.data.local.SeekBarDrag
import io.github.aedev.flow.data.local.SeekIndicatorStyle
import io.github.aedev.flow.data.local.SpeedSwipeSide
import io.github.aedev.flow.data.local.VideoDelayPreferences
import io.github.aedev.flow.data.lyrics.LyricsProviderOrder
import io.github.aedev.flow.player.musicvideo.MusicVideoQuality
import io.github.aedev.flow.player.stream.CaptionTrackResolver
import io.github.aedev.flow.service.HeadphoneResume
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction
import io.github.aedev.flow.ui.components.videoplayer.info.WatchActionOrder
import io.github.aedev.flow.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** A lyrics provider as the provider sheet lists it: in the user's order, with its switch. */
data class LyricsProviderState(
    val name: String,
    val enabled: Boolean,
)

/** A button under a video as the action buttons sheet lists it: in the user's order, with its switch. */
internal data class WatchActionState(
    val action: WatchAction,
    val visible: Boolean,
)

/** Player & playback and its Buffer sub-page. */
@HiltViewModel
class PlaybackSettingsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: PlayerPreferences,
        private val videoDelay: VideoDelayPreferences,
    ) : SettingsViewModel() {
        private val overlay = PlayerOverlayPreferences()

        val backgroundPlay = preferences.backgroundPlayEnabled.asState(DEFAULT_BACKGROUND_PLAY_ENABLED)
        val keepPlayingAfterSwipe = preferences.keepPlayingAfterSwipe.asState(DEFAULT_KEEP_PLAYING_AFTER_SWIPE)
        val autoplay = preferences.autoplayEnabled.asState(true)
        val startPaused = preferences.startVideosPaused.asState(false)
        val openFullscreen = preferences.openVideosFullscreen.asState(false)
        val tiltFullscreen = preferences.tiltFullscreenRotationLocked.asState(false)
        val queueAutoplay = preferences.queueAutoplayEnabled.asState(true)
        val autoplayCountdown = preferences.autoplayCountdownSeconds.asState(0)
        val loopAll = preferences.videoLoopEnabled.asState(false)
        val skipSilence = preferences.skipSilenceEnabled.asState(false)
        val playDuringCalls = preferences.playDuringCalls.asState(false)
        val rememberSpeed = preferences.rememberPlaybackSpeed.asState(false)
        val musicNormalSpeed = preferences.musicAtNormalSpeed.asState(false)
        val speedPerChannel = preferences.speedPerChannel.asState(false)

        val customSpeeds = preferences.customSpeedsEnabled.asState(false)
        val customSpeedPresets =
            preferences.customSpeedPresets
                .map(::parseSpeedPresets)
                .asState(emptyList())
        val speedSlider = preferences.speedSliderEnabled.asState(false)
        val longPressSpeed = preferences.longPressPlaybackSpeed.asState(DEFAULT_LONG_PRESS_SPEED)

        val doubleTapSeek = preferences.doubleTapSeekSeconds.asState(DEFAULT_DOUBLE_TAP_SEEK)
        val seekZone = preferences.doubleTapSeekZone.asState(DoubleTapSeekZone.NORMAL)
        val seekIndicatorStyle = preferences.seekIndicatorStyle.asState(SeekIndicatorStyle.DOME)
        val brightnessGesture = preferences.brightnessSwipeGesturesEnabled.asState(true)
        val rememberBrightness = preferences.rememberBrightnessEnabled.asState(false)
        val volumeGesture = preferences.volumeSwipeGesturesEnabled.asState(true)
        val volumeBoost = preferences.allowVolumeBoost.asState(false)
        val speedSwipeSide = preferences.speedSwipeSide.asState(SpeedSwipeSide.OFF)
        val speedSwipeStep = preferences.speedSwipeStep.asState(DEFAULT_SPEED_SWIPE_STEP)
        val twoFingerSpeedSwipe = preferences.twoFingerSpeedSwipe.asState(false)
        val pinchZoomMode = preferences.pinchZoomMode.asState(PinchZoomMode.ZOOM_IN_OUT)
        val holdSpeedSlide = preferences.holdSpeedSlide.asState(true)
        val controlsShowDelay = preferences.controlsShowDelay.asState(ControlsShowDelay.DOUBLE_TAP)
        val seekGesture = preferences.seekSwipeGesturesEnabled.asState(true)
        val moreVideosGesture = preferences.moreVideosSwipeEnabled.asState(true)
        val chapterSkipGesture = preferences.chapterSkipGestureEnabled.asState(true)
        val controlsWhileLoading = preferences.showControlsWhileLoading.asState(overlay.showControlsWhileLoading)

        val castButton = preferences.overlayCastEnabled.asState(overlay.castEnabled)
        val audioOnlyButton = preferences.overlayAudioOnlyEnabled.asState(overlay.audioOnlyEnabled)
        val captionsButton = preferences.overlayCcEnabled.asState(overlay.captionsEnabled)
        val pipButton = preferences.overlayPipEnabled.asState(overlay.pipEnabled)
        val autoplayButton = preferences.overlayAutoplayEnabled.asState(overlay.autoplayEnabled)
        val sleepTimerButton = preferences.overlaySleepTimerEnabled.asState(overlay.sleepTimerEnabled)
        val saveFrameButton = preferences.overlaySaveFrameEnabled.asState(overlay.saveFrameEnabled)
        val lockButton = preferences.overlayLockModeEnabled.asState(false)
        val speedIndicator = preferences.overlaySpeedIndicatorEnabled.asState(overlay.speedIndicatorEnabled)
        val commentsButton = preferences.overlayCommentsEnabled.asState(overlay.commentsEnabled)
        val fullscreenActionRow = preferences.overlayFullscreenActionsEnabled.asState(overlay.fullscreenActionsEnabled)
        val sponsorBlockButton = preferences.overlaySponsorBlockEnabled.asState(overlay.sponsorBlockEnabled)
        val nextPrevButtons = preferences.overlayNextPrevEnabled.asState(overlay.nextPrevButtonsEnabled)
        val notificationSeekButtons = preferences.notificationSeekButtons.asState(false)
        val videoNotificationButtons = preferences.videoNotificationButtons.asState(NotificationButtonPair.videoDefault())
        val musicNotificationButtons = preferences.musicNotificationButtons.asState(NotificationButtonPair.musicDefault())

        val autoPip = preferences.autoPipEnabled.asState(true)
        val pipSeekButtons = preferences.pipSeekButtons.asState(false)
        val continueWatchingMiniPlayer = preferences.miniPlayerContinueWatchingEnabled.asState(true)
        val minimizeToAudioBar = preferences.minimizeToAudioBar.asState(false)
        val audioBarTap = preferences.audioBarTap.asState(AudioBarTap.SOUND_ONLY_PLAYER)
        val sheetSpeed = preferences.playerSheetSpeed.asState(PlayerSheetSpeed.STANDARD)
        val seekBarDrag = preferences.seekBarDrag.asState(SeekBarDrag.FROM_PLAYHEAD)
        val restoreMusicMiniPlayer = preferences.showRestoredMusicMiniPlayer.asState(true)
        val openMusicPlayerOnPlay = preferences.openMusicPlayerOnPlay.asState(false)

        val audioLanguage = preferences.preferredAudioLanguage.asState(ORIGINAL_AUDIO)
        val subtitleLanguage = preferences.preferredSubtitleLanguage.asState(CaptionTrackResolver.NO_PREFERRED_LANGUAGE)
        val autoCaptions = preferences.autoEnableSubtitles.asState(false)

        val relatedVideos = preferences.showRelatedVideos.asState(true)
        val relatedCollections = preferences.showRelatedCollections.asState(true)
        val relatedCardStyle = preferences.playerRelatedCardStyle.asState(PlayerRelatedCardStyle.FULL_WIDTH)
        val titleLines = preferences.videoTitleMaxLines.asState(1)
        val hashtagsAboveTitle = preferences.videoHashtagsAboveTitle.asState(true)
        val combineShare = preferences.combineShareActions.asState(false)
        val iconOnlyActions = preferences.iconOnlyWatchActions.asState(false)
        internal val watchActions =
            combine(
                preferences.watchActionOrder,
                preferences.hiddenWatchActions,
                preferences.aiListReportEnabled,
                preferences.combineShareActions,
            ) { order, hidden, aiReport, combineShare ->
                WatchActionOrder
                    .withShare(WatchActionOrder.available(WatchActionOrder.ordered(order), aiReportEnabled = aiReport), combineShare)
                    .map { WatchActionState(it, it.name !in hidden) }
            }.asState(WatchActionOrder.DEFAULT.map { WatchActionState(it, true) })
        val comments = preferences.commentsEnabled.asState(true)
        val liveChat = preferences.liveChatEnabled.asState(true)
        val liveChatInBackground = preferences.liveChatInBackground.asState(false)
        val commentsPreview = preferences.commentsPreviewEnabled.asState(true)
        val commentProfileTap = preferences.commentProfileTap.asState(CommentProfileTap.TAP)
        val commentGifs = preferences.commentGifsEnabled.asState(true)
        val commentGifsWifiOnly = preferences.commentGifsWifiOnly.asState(false)

        val shortsContent = preferences.shortsContentEnabled.asState(true)
        val disableShortsPlayer = preferences.disableShortsPlayer.asState(false)
        val shortsPlayerPrompt = preferences.showShortsPlayerPrompt.asState(true)
        val shortsPlaybackMode = preferences.shortsPlaybackMode.asState(ShortsPlaybackModes.LOOP)
        val shortsAutoScrollSeconds = preferences.shortsAutoScrollSeconds.asState(DEFAULT_SHORTS_AUTO_SCROLL)
        val shortsBackgroundPlay = preferences.shortsBackgroundPlay.asState(false)
        val shortsPip = preferences.shortsPipEnabled.asState(false)
        val shortsContinueIntoFeed = preferences.shortsQueueContinuesIntoFeed.asState(true)

        val endlessRadio = preferences.musicEndlessRadioEnabled.asState(true)
        val similarMix = preferences.musicRadioSimilarMix.asState(true)
        val musicVideoSwitch = preferences.musicVideoSwitch.asState(false)
        val musicVideoQuality = preferences.musicVideoQuality.asState(MusicVideoQuality.AUTO)
        val pauseMusicWhenMuted = preferences.pauseMusicWhenMuted.asState(false)
        val musicNormalizeVolume = preferences.musicLoudnessNormalizationEnabled.asState(DEFAULT_MUSIC_LOUDNESS_NORMALIZATION)
        val pauseVideoWhenMuted = preferences.pauseVideoWhenMuted.asState(false)
        val resumeRewindSeconds = preferences.resumeRewindSeconds.asState(0)
        val resumeRewindMinPauseSeconds = preferences.resumeRewindMinPauseSeconds.asState(DEFAULT_RESUME_REWIND_MIN_PAUSE)
        val musicResume = preferences.musicResumeLongTracks.asState(false)
        val crossfadeEnabled = preferences.musicCrossfadeEnabled.asState(false)
        val crossfadeMs = preferences.musicCrossfadeMs.asState(DEFAULT_CROSSFADE_MS)
        val crossfadeKeepAlbums = preferences.musicCrossfadeKeepAlbums.asState(true)
        val crossfadeCurve = preferences.musicCrossfadeCurve.asState(CrossfadeCurve.EQUAL_POWER)

        val crossfadeOnAutoAdvance = preferences.musicCrossfadeOnAutoAdvance.asState(true)
        val crossfadeOnManualSkip = preferences.musicCrossfadeOnManualSkip.asState(true)

        fun setCrossfadeCurve(curve: CrossfadeCurve) = write { preferences.setMusicCrossfadeCurve(curve) }

        fun setCrossfadeOnAutoAdvance(enabled: Boolean) = write { preferences.setMusicCrossfadeOnAutoAdvance(enabled) }

        fun setCrossfadeOnManualSkip(enabled: Boolean) = write { preferences.setMusicCrossfadeOnManualSkip(enabled) }

        fun setCrossfadeEnabled(enabled: Boolean) = write { preferences.setMusicCrossfadeEnabled(enabled) }

        fun setCrossfadeMs(ms: Long) = write { preferences.setMusicCrossfadeMs(ms.toInt()) }

        fun setCrossfadeKeepAlbums(enabled: Boolean) = write { preferences.setMusicCrossfadeKeepAlbums(enabled) }

        val pauseFadeEnabled = preferences.musicPauseFadeEnabled.asState(false)
        val pauseFadeMs = preferences.musicPauseFadeMs.asState(DEFAULT_PAUSE_FADE_MS)

        fun setPauseFadeEnabled(enabled: Boolean) = write { preferences.setMusicPauseFadeEnabled(enabled) }

        fun setPauseFadeMs(ms: Long) = write { preferences.setMusicPauseFadeMs(ms.toInt()) }

        val seekCrossfadeEnabled = preferences.musicSeekCrossfadeEnabled.asState(false)
        val seekCrossfadeMs = preferences.musicSeekCrossfadeMs.asState(DEFAULT_SEEK_CROSSFADE_MS)

        fun setSeekCrossfadeEnabled(enabled: Boolean) = write { preferences.setMusicSeekCrossfadeEnabled(enabled) }

        fun setSeekCrossfadeMs(ms: Long) = write { preferences.setMusicSeekCrossfadeMs(ms.toInt()) }

        val trackGapMs = preferences.musicTrackGapMs.asState(0)
        val trackGapKeepAlbums = preferences.musicTrackGapKeepAlbums.asState(true)

        fun setTrackGapMs(ms: Long) = write { preferences.setMusicTrackGapMs(ms.toInt()) }

        fun setTrackGapKeepAlbums(enabled: Boolean) = write { preferences.setMusicTrackGapKeepAlbums(enabled) }

        val resumeFromHeadphones = preferences.resumeFromHeadphones.asState(true)
        val musicSpeedSwipe = preferences.musicSpeedSwipe.asState(false)
        val musicVolumeSwipe = preferences.musicVolumeSwipe.asState(false)
        val lockScreenPlayer = preferences.lockScreenPlayer.asState(false)
        val lyricsOnLockScreen = preferences.lyricsOnLockScreen.asState(false)
        val lyricsInMiniPlayer = preferences.lyricsInMiniPlayer.asState(false)
        val lyricsOnLockScreenDelayMs = preferences.lyricsOnLockScreenDelayMs.asState(0)
        val lyricsSponsorBlockTiming = preferences.lyricsSponsorBlockTiming.asState(false)
        val lyricsOnDemand = preferences.lyricsOnDemand.asState(false)
        val normalizeVolume = preferences.videoVolumeNormalizationEnabled.asState(DEFAULT_VIDEO_VOLUME_NORMALIZATION)
        val stableVolume = preferences.videoStableVolume.asState(DEFAULT_VIDEO_STABLE_VOLUME)
        val videoDelayMs = videoDelay.timing.map { it.milliseconds }.asState(0)
        val videoDelayBluetoothOnly = videoDelay.timing.map { it.bluetoothOnly }.asState(true)
        val videoDelayMenu = videoDelay.showInMenu.asState(false)
        val videoDelayButton = videoDelay.showButton.asState(false)
        val lyricsProviders =
            combine(preferences.lyricsProviderOrder, preferences.allLyricsProviderEnabledStates()) { order, enabled ->
                LyricsProviderOrder.resolve(order).map { LyricsProviderState(it, enabled[it] ?: true) }
            }.asState(LyricsProviderOrder.DEFAULT.map { LyricsProviderState(it, true) })

        fun setBackgroundPlay(value: Boolean) = write { preferences.setBackgroundPlayEnabled(value) }

        fun setKeepPlayingAfterSwipe(value: Boolean) = write { preferences.setKeepPlayingAfterSwipe(value) }

        fun setResumeFromHeadphones(value: Boolean) {
            if (!value) HeadphoneResume.block(context)
            write { preferences.setResumeFromHeadphones(value) }
        }

        fun setStartPaused(value: Boolean) = write { preferences.setStartVideosPaused(value) }

        fun setOpenFullscreen(value: Boolean) = write { preferences.setOpenVideosFullscreen(value) }

        fun setTiltFullscreen(value: Boolean) = write { preferences.setTiltFullscreenRotationLocked(value) }

        fun setAutoplay(value: Boolean) = write { preferences.setAutoplayEnabled(value && !loopAll.value) }

        fun setQueueAutoplay(value: Boolean) = write { preferences.setQueueAutoplayEnabled(value && !loopAll.value) }

        fun setAutoplayCountdown(value: Int) = write { preferences.setAutoplayCountdownSeconds(value) }

        fun setLoopAll(value: Boolean) = write { preferences.setVideoLoopEnabled(value) }

        fun setSkipSilence(value: Boolean) = write { preferences.setSkipSilenceEnabled(value) }

        fun setPlayDuringCalls(value: Boolean) = write { preferences.setPlayDuringCalls(value) }

        fun setRememberSpeed(value: Boolean) = write { preferences.setRememberPlaybackSpeed(value) }

        fun setMusicNormalSpeed(value: Boolean) = write { preferences.setMusicAtNormalSpeed(value) }

        fun setSpeedPerChannel(value: Boolean) = write { preferences.setSpeedPerChannel(value) }

        fun setCustomSpeeds(value: Boolean) = write { preferences.setCustomSpeedsEnabled(value) }

        fun addSpeedPreset(speed: Float) =
            write { preferences.setCustomSpeedPresets(serializeSpeedPresets(customSpeedPresets.value + speed)) }

        fun removeSpeedPreset(speed: Float) =
            write {
                preferences.setCustomSpeedPresets(
                    serializeSpeedPresets(customSpeedPresets.value - speed),
                )
            }

        fun setSpeedSlider(value: Boolean) = write { preferences.setSpeedSliderEnabled(value) }

        fun setLongPressSpeed(value: Float) = write { preferences.setLongPressPlaybackSpeed(value) }

        fun setDoubleTapSeek(value: Int) = write { preferences.setDoubleTapSeekSeconds(value) }

        fun setSeekZone(zone: DoubleTapSeekZone) = write { preferences.setDoubleTapSeekZone(zone) }

        fun setSeekIndicatorStyle(style: SeekIndicatorStyle) = write { preferences.setSeekIndicatorStyle(style) }

        fun setSpeedSwipeSide(side: SpeedSwipeSide) = write { preferences.setSpeedSwipeSide(side) }

        fun setSpeedSwipeStep(step: Float) = write { preferences.setSpeedSwipeStep(step) }

        fun setTwoFingerSpeedSwipe(enabled: Boolean) = write { preferences.setTwoFingerSpeedSwipe(enabled) }

        fun setPinchZoomMode(mode: PinchZoomMode) = write { preferences.setPinchZoomMode(mode) }

        fun setHoldSpeedSlide(enabled: Boolean) = write { preferences.setHoldSpeedSlide(enabled) }

        fun setControlsShowDelay(delay: ControlsShowDelay) = write { preferences.setControlsShowDelay(delay) }

        fun setBrightnessGesture(value: Boolean) = write { preferences.setBrightnessSwipeGesturesEnabled(value) }

        fun setRememberBrightness(value: Boolean) = write { preferences.setRememberBrightnessEnabled(value) }

        fun setVolumeGesture(value: Boolean) = write { preferences.setVolumeSwipeGesturesEnabled(value) }

        fun setVolumeBoost(value: Boolean) = write { preferences.setAllowVolumeBoost(value) }

        fun setSeekGesture(value: Boolean) = write { preferences.setSeekSwipeGesturesEnabled(value) }

        fun setMoreVideosGesture(value: Boolean) = write { preferences.setMoreVideosSwipeEnabled(value) }

        fun setChapterSkipGesture(value: Boolean) = write { preferences.setChapterSkipGestureEnabled(value) }

        fun setControlsWhileLoading(value: Boolean) = write { preferences.setShowControlsWhileLoading(value) }

        fun setCastButton(value: Boolean) = write { preferences.setOverlayCastEnabled(value) }

        fun setAudioOnlyButton(value: Boolean) = write { preferences.setOverlayAudioOnlyEnabled(value) }

        fun setCaptionsButton(value: Boolean) = write { preferences.setOverlayCcEnabled(value) }

        fun setPipButton(value: Boolean) =
            write {
                preferences.setOverlayPipEnabled(value)
                preferences.setManualPipButtonEnabled(value)
            }

        fun setAutoplayButton(value: Boolean) = write { preferences.setOverlayAutoplayEnabled(value) }

        fun setSleepTimerButton(value: Boolean) = write { preferences.setOverlaySleepTimerEnabled(value) }

        fun setSaveFrameButton(value: Boolean) = write { preferences.setOverlaySaveFrameEnabled(value) }

        fun setLockButton(value: Boolean) = write { preferences.setOverlayLockModeEnabled(value) }

        fun setSpeedIndicator(value: Boolean) = write { preferences.setOverlaySpeedIndicatorEnabled(value) }

        fun setCommentsButton(value: Boolean) = write { preferences.setOverlayCommentsEnabled(value) }

        fun setFullscreenActionRow(value: Boolean) = write { preferences.setOverlayFullscreenActionsEnabled(value) }

        fun setSponsorBlockButton(value: Boolean) = write { preferences.setOverlaySponsorBlockEnabled(value) }

        fun setNextPrevButtons(value: Boolean) = write { preferences.setOverlayNextPrevEnabled(value) }

        fun setNotificationSeekButtons(value: Boolean) = write { preferences.setNotificationSeekButtons(value) }

        fun setVideoNotificationButtons(value: NotificationButtonPair) = write { preferences.setVideoNotificationButtons(value) }

        fun setMusicNotificationButtons(value: NotificationButtonPair) = write { preferences.setMusicNotificationButtons(value) }

        fun setAutoPip(value: Boolean) = write { preferences.setAutoPipEnabled(value) }

        fun setPipSeekButtons(value: Boolean) = write { preferences.setPipSeekButtons(value) }

        fun setContinueWatchingMiniPlayer(value: Boolean) = write { preferences.setMiniPlayerContinueWatchingEnabled(value) }

        fun setMinimizeToAudioBar(value: Boolean) = write { preferences.setMinimizeToAudioBar(value) }

        fun setAudioBarTap(tap: AudioBarTap) = write { preferences.setAudioBarTap(tap) }

        fun setSheetSpeed(speed: PlayerSheetSpeed) = write { preferences.setPlayerSheetSpeed(speed) }

        fun setSeekBarDrag(drag: SeekBarDrag) = write { preferences.setSeekBarDrag(drag) }

        fun setRestoreMusicMiniPlayer(value: Boolean) = write { preferences.setShowRestoredMusicMiniPlayer(value) }

        fun setOpenMusicPlayerOnPlay(value: Boolean) = write { preferences.setOpenMusicPlayerOnPlay(value) }

        fun setAudioLanguage(value: String) = write { preferences.setPreferredAudioLanguage(value) }

        fun setSubtitleLanguage(value: String) = write { preferences.setPreferredSubtitleLanguage(value) }

        fun setAutoCaptions(value: Boolean) = write { preferences.setAutoEnableSubtitles(value) }

        fun setRelatedVideos(value: Boolean) = write { preferences.setShowRelatedVideos(value) }

        fun setRelatedCollections(value: Boolean) = write { preferences.setShowRelatedCollections(value) }

        fun setRelatedCardStyle(value: PlayerRelatedCardStyle) = write { preferences.setPlayerRelatedCardStyle(value) }

        fun setTitleLines(value: Int) = write { preferences.setVideoTitleMaxLines(value) }

        fun setHashtagsAboveTitle(value: Boolean) = write { preferences.setVideoHashtagsAboveTitle(value) }

        fun setComments(value: Boolean) = write { preferences.setCommentsEnabled(value) }

        fun setLiveChat(value: Boolean) = write { preferences.setLiveChatEnabled(value) }

        fun setLiveChatInBackground(value: Boolean) = write { preferences.setLiveChatInBackground(value) }

        fun setCommentsPreview(value: Boolean) = write { preferences.setCommentsPreviewEnabled(value) }

        fun setCommentProfileTap(value: CommentProfileTap) = write { preferences.setCommentProfileTap(value) }

        fun setCommentGifs(value: Boolean) = write { preferences.setCommentGifsEnabled(value) }

        fun setCommentGifsWifiOnly(value: Boolean) = write { preferences.setCommentGifsWifiOnly(value) }

        fun setDisableShortsPlayer(value: Boolean) = write { preferences.setDisableShortsPlayer(value) }

        fun setShortsPlayerPrompt(value: Boolean) = write { preferences.setShowShortsPlayerPrompt(value) }

        fun setShortsPlaybackMode(value: String) = write { preferences.setShortsPlaybackMode(value) }

        fun setShortsAutoScrollSeconds(value: Int) = write { preferences.setShortsAutoScrollSeconds(value) }

        fun setShortsBackgroundPlay(value: Boolean) = write { preferences.setShortsBackgroundPlay(value) }

        fun setShortsPip(value: Boolean) = write { preferences.setShortsPipEnabled(value) }

        fun setShortsContinueIntoFeed(value: Boolean) = write { preferences.setShortsQueueContinuesIntoFeed(value) }

        fun setEndlessRadio(value: Boolean) = write { preferences.setMusicEndlessRadioEnabled(value) }

        fun setSimilarMix(value: Boolean) = write { preferences.setMusicRadioSimilarMix(value) }

        fun setMusicVideoSwitch(value: Boolean) = write { preferences.setMusicVideoSwitch(value) }

        fun setMusicVideoQuality(value: MusicVideoQuality) = write { preferences.setMusicVideoQuality(value) }

        fun setPauseMusicWhenMuted(value: Boolean) = write { preferences.setPauseMusicWhenMuted(value) }

        fun setPauseVideoWhenMuted(value: Boolean) = write { preferences.setPauseVideoWhenMuted(value) }

        fun setResumeRewindSeconds(value: Int) = write { preferences.setResumeRewindSeconds(value) }

        fun setResumeRewindMinPauseSeconds(value: Int) = write { preferences.setResumeRewindMinPauseSeconds(value) }

        fun setMusicResume(value: Boolean) = write { preferences.setMusicResumeLongTracks(value) }

        fun setMusicSpeedSwipe(value: Boolean) = write { preferences.setMusicSpeedSwipe(value) }

        fun setMusicVolumeSwipe(value: Boolean) = write { preferences.setMusicVolumeSwipe(value) }

        fun setLockScreenPlayer(value: Boolean) = write { preferences.setLockScreenPlayer(value) }

        fun setLyricsOnLockScreen(value: Boolean) = write { preferences.setLyricsOnLockScreen(value) }

        fun setLyricsInMiniPlayer(value: Boolean) = write { preferences.setLyricsInMiniPlayer(value) }

        fun setLyricsOnLockScreenDelayMs(delayMs: Int) = write { preferences.setLyricsOnLockScreenDelayMs(delayMs) }

        fun setLyricsSponsorBlockTiming(value: Boolean) = write { preferences.setLyricsSponsorBlockTiming(value) }

        fun setLyricsOnDemand(value: Boolean) = write { preferences.setLyricsOnDemand(value) }

        fun setNormalizeVolume(value: Boolean) = write { preferences.setVideoVolumeNormalizationEnabled(value) }

        fun setStableVolume(value: Boolean) = write { preferences.setVideoStableVolume(value) }

        fun setVideoDelayMs(value: Int) = write { videoDelay.setDelayMs(value) }

        fun setVideoDelayBluetoothOnly(value: Boolean) = write { videoDelay.setBluetoothOnly(value) }

        fun setVideoDelayMenu(value: Boolean) = write { videoDelay.setShowInMenu(value) }

        fun setVideoDelayButton(value: Boolean) = write { videoDelay.setShowButton(value) }

        fun setMusicNormalizeVolume(value: Boolean) = write { preferences.setMusicLoudnessNormalizationEnabled(value) }

        fun setLyricsProviderEnabled(
            name: String,
            enabled: Boolean,
        ) = write { preferences.setLyricsProviderEnabled(name, enabled) }

        fun setLyricsProviderOrder(names: List<String>) = write { preferences.setLyricsProviderOrder(LyricsProviderOrder.serialize(names)) }

        internal fun setWatchActionOrder(shown: List<WatchAction>) =
            write {
                val all = WatchActionOrder.ordered(preferences.watchActionOrder.first())
                preferences.setWatchActionOrder(WatchActionOrder.serialize(WatchActionOrder.reorderShown(all, shown)))
            }

        fun setCombineShare(combine: Boolean) = write { preferences.setCombineShareActions(combine) }

        fun setIconOnlyActions(iconOnly: Boolean) = write { preferences.setIconOnlyWatchActions(iconOnly) }

        internal fun setWatchActionVisible(
            action: WatchAction,
            visible: Boolean,
        ) = write { preferences.setWatchActionHidden(action.name, hidden = !visible) }

        fun resetWatchActions() = write { preferences.resetWatchActions() }

        companion object {
            const val ORIGINAL_AUDIO = "original"
            const val DEFAULT_LONG_PRESS_SPEED = 2.0f
            const val DEFAULT_DOUBLE_TAP_SEEK = 10
            const val DEFAULT_RESUME_REWIND_MIN_PAUSE = 30
            const val RESUME_REWIND_MAX_SECONDS = 30
            const val RESUME_REWIND_STEP_SECONDS = 5
            const val RESUME_REWIND_MAX_PAUSE_SECONDS = 300
            const val RESUME_REWIND_PAUSE_STEP_SECONDS = 15
            const val DEFAULT_SHORTS_AUTO_SCROLL = 10
        }
    }

/** The stored values of the Shorts playback mode preference. */
object ShortsPlaybackModes {
    const val LOOP = "loop"
    const val PLAY_ONCE = "play_once"
    const val AUTO_NEXT = "auto_next"
    const val AUTO_INTERVAL = "auto_interval"
}
