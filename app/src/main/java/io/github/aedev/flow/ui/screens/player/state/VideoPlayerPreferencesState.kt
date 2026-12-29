package io.github.aedev.flow.ui.screens.player.state

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.data.local.ControlsShowDelay
import io.github.aedev.flow.data.local.DEFAULT_SPEED_SWIPE_STEP
import io.github.aedev.flow.data.local.DEFAULT_SPHERICAL_DRAG_SPEED
import io.github.aedev.flow.data.local.DoubleTapSeekZone
import io.github.aedev.flow.data.local.FullscreenPictureSize
import io.github.aedev.flow.data.local.FullscreenSidePanelWidth
import io.github.aedev.flow.data.local.GestureOverlayStyle
import io.github.aedev.flow.data.local.HomeFeedColumns
import io.github.aedev.flow.data.local.IdleProgressBar
import io.github.aedev.flow.data.local.PinchZoomMode
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlayerRelatedCardStyle
import io.github.aedev.flow.data.local.SeekIndicatorStyle
import io.github.aedev.flow.data.local.SpeedSwipeSide
import io.github.aedev.flow.data.local.SponsorBlockSkipButtonStyle
import io.github.aedev.flow.player.stream.CaptionTrackResolver
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleStyle
import io.github.aedev.flow.ui.screens.player.VideoDelayUiState
import io.github.aedev.flow.ui.screens.player.sharedVideoDelayViewModel

/**
 * One snapshot of every [PlayerPreferences] flow the video player overlay reads, plus the store
 * itself for the handful of writes the overlay performs. A fresh instance per composition keeps
 * the identity semantics of the individual `by collectAsState()` locals it replaced.
 */
@Stable
internal class VideoPlayerPreferencesState(
    val preferences: PlayerPreferences,
    val videoDelay: VideoDelayUiState,
    val brightnessSwipeGesturesEnabled: Boolean,
    val rememberBrightnessEnabled: Boolean,
    val rememberedBrightnessLevel: Float,
    val volumeSwipeGesturesEnabled: Boolean,
    val seekSwipeGesturesEnabled: Boolean,
    val moreVideosSwipeEnabled: Boolean,
    val chapterSkipGestureEnabled: Boolean,
    val allowVolumeBoost: Boolean,
    val gestureOverlayStyle: GestureOverlayStyle,
    val sbSubmitEnabled: Boolean,
    val sbSkipNoticeEnabled: Boolean,
    val sbSkipButtonStyle: SponsorBlockSkipButtonStyle,
    val sponsorBlockEnabled: Boolean,
    val doubleTapSeekSeconds: Int,
    val doubleTapSeekZone: DoubleTapSeekZone,
    val controlsShowDelay: ControlsShowDelay,
    val seekIndicatorStyle: SeekIndicatorStyle,
    val longPressPlaybackSpeed: Float,
    val speedSwipeSide: SpeedSwipeSide,
    val speedSwipeStep: Float,
    val twoFingerSpeedSwipe: Boolean,
    val pinchZoomMode: PinchZoomMode,
    val holdSpeedSlide: Boolean,
    val disableShortsPlayer: Boolean,
    val showShortsPlayerPrompt: Boolean,
    val savedSubtitleStyle: SubtitleStyle,
    val rememberPlaybackSpeed: Boolean,
    val ambientModeEnabled: Boolean,
    val sphericalMotionEnabled: Boolean,
    val sphericalDragSpeed: Float,
    val ambientGlowEnabled: Boolean,
    val ambientImmersiveEnabled: Boolean,
    val ambientImmersiveScrollDim: Boolean,
    val ambientGlowInBatterySaver: Boolean,
    val ambientResponsive: Boolean,
    val adaptivePlayerSizeEnabled: Boolean,
    val idleProgressBar: IdleProgressBar,
    val playerScrollAwayEnabled: Boolean,
    val groupedQualitySelectorEnabled: Boolean,
    val lockModeEnabled: Boolean,
    val commentsEnabled: Boolean,
    val preferredSubtitleLanguage: String,
    val transcriptLanguage: String,
    val commentsPreviewEnabled: Boolean,
    val sidePaneComments: Boolean,
    val showRelatedVideos: Boolean,
    val showRelatedCollections: Boolean,
    val relatedCardStyle: PlayerRelatedCardStyle,
    val feedColumns: HomeFeedColumns,
    val deArrowEnabled: Boolean,
    val tiltFullscreenRotationLocked: Boolean,
    val fullscreenSidePanelWidth: FullscreenSidePanelWidth,
    val fullscreenStartSize: FullscreenPictureSize,
)

@Composable
internal fun rememberVideoPlayerPreferences(
    context: Context,
    videoDelay: VideoDelayUiState = sharedVideoDelayViewModel().uiState.collectAsStateWithLifecycle().value,
): VideoPlayerPreferencesState {
    val playerPreferences = remember { PlayerPreferences(context) }
    val brightnessSwipeGesturesEnabled by playerPreferences.brightnessSwipeGesturesEnabled.collectAsState(initial = true)
    val rememberBrightnessEnabled by playerPreferences.rememberBrightnessEnabled.collectAsState(initial = false)
    val rememberedBrightnessLevel by playerPreferences.rememberedBrightnessLevel.collectAsState(initial = -1f)
    val volumeSwipeGesturesEnabled by playerPreferences.volumeSwipeGesturesEnabled.collectAsState(initial = true)
    val seekSwipeGesturesEnabled by playerPreferences.seekSwipeGesturesEnabled.collectAsState(initial = true)
    val moreVideosSwipeEnabled by playerPreferences.moreVideosSwipeEnabled.collectAsState(initial = true)
    val chapterSkipGestureEnabled by playerPreferences.chapterSkipGestureEnabled.collectAsState(initial = true)
    val allowVolumeBoost by playerPreferences.allowVolumeBoost.collectAsState(initial = false)
    val gestureOverlayStyle by
        playerPreferences.gestureOverlayStyle.collectAsState(initial = GestureOverlayStyle.CIRCULAR)
    val sbSubmitEnabled by playerPreferences.sbSubmitEnabled.collectAsState(initial = false)
    val sbSkipNoticeEnabled by playerPreferences.sbSkipNoticeEnabled.collectAsState(initial = true)
    val sbSkipButtonStyle by playerPreferences.sbSkipButtonStyle.collectAsState(initial = SponsorBlockSkipButtonStyle.FULL)
    val sponsorBlockEnabled by playerPreferences.sponsorBlockEnabled.collectAsState(initial = false)
    val doubleTapSeekSeconds by playerPreferences.doubleTapSeekSeconds.collectAsState(initial = 10)
    val doubleTapSeekZone by playerPreferences.doubleTapSeekZone.collectAsState(initial = DoubleTapSeekZone.NORMAL)
    val controlsShowDelay by playerPreferences.controlsShowDelay.collectAsState(initial = ControlsShowDelay.DOUBLE_TAP)
    val seekIndicatorStyle by playerPreferences.seekIndicatorStyle.collectAsState(initial = SeekIndicatorStyle.DOME)
    val longPressPlaybackSpeed by playerPreferences.longPressPlaybackSpeed.collectAsState(initial = 2.0f)
    val speedSwipeSide by playerPreferences.speedSwipeSide.collectAsState(initial = SpeedSwipeSide.OFF)
    val speedSwipeStep by playerPreferences.speedSwipeStep.collectAsState(initial = DEFAULT_SPEED_SWIPE_STEP)
    val twoFingerSpeedSwipe by playerPreferences.twoFingerSpeedSwipe.collectAsState(initial = false)
    val pinchZoomMode by playerPreferences.pinchZoomMode.collectAsState(initial = PinchZoomMode.ZOOM_IN_OUT)
    val holdSpeedSlide by playerPreferences.holdSpeedSlide.collectAsState(initial = true)
    val disableShortsPlayer by playerPreferences.effectiveDisableShortsPlayer.collectAsState(initial = false)
    val showShortsPlayerPrompt by playerPreferences.showShortsPlayerPrompt.collectAsState(initial = true)
    val savedSubtitleStyle by playerPreferences.subtitleStyle.collectAsState(initial = SubtitleStyle())
    val rememberPlaybackSpeed by playerPreferences.rememberPlaybackSpeed.collectAsState(initial = false)
    val ambientModeEnabled by playerPreferences.videoAmbientModeEnabled.collectAsState(initial = false)
    val sphericalMotionEnabled by playerPreferences.sphericalMotionEnabled.collectAsState(initial = true)
    val sphericalDragSpeed by playerPreferences.sphericalDragSpeed.collectAsState(initial = DEFAULT_SPHERICAL_DRAG_SPEED)
    val ambientGlowEnabled by playerPreferences.videoAmbientGlowEnabled.collectAsState(initial = false)
    val ambientImmersiveEnabled by playerPreferences.videoAmbientImmersiveEnabled.collectAsState(initial = false)
    val ambientImmersiveScrollDim by playerPreferences.videoAmbientImmersiveScrollDim.collectAsState(initial = true)
    val ambientGlowInBatterySaver by playerPreferences.videoAmbientGlowInBatterySaver.collectAsState(initial = false)
    val ambientResponsive by playerPreferences.videoAmbientResponsive.collectAsState(initial = false)
    val adaptivePlayerSizeEnabled by playerPreferences.adaptivePlayerSizeEnabled.collectAsState(initial = true)
    val idleProgressBar by playerPreferences.idleProgressBar.collectAsState(initial = IdleProgressBar.ON_VIDEO)
    val playerScrollAwayEnabled by playerPreferences.playerScrollAwayEnabled.collectAsState(initial = false)
    val groupedQualitySelectorEnabled by playerPreferences.groupedQualitySelectorEnabled.collectAsState(initial = false)
    val lockModeEnabled by playerPreferences.overlayLockModeEnabled.collectAsState(initial = false)
    val commentsEnabled by playerPreferences.commentsEnabled.collectAsState(initial = true)
    val preferredSubtitleLanguage by playerPreferences.preferredSubtitleLanguage
        .collectAsState(initial = CaptionTrackResolver.NO_PREFERRED_LANGUAGE)
    val transcriptLanguage by playerPreferences.transcriptLanguage
        .collectAsState(initial = CaptionTrackResolver.NO_PREFERRED_LANGUAGE)
    val commentsPreviewEnabled by playerPreferences.commentsPreviewEnabled.collectAsState(initial = true)
    val sidePaneComments by playerPreferences.sidePaneComments.collectAsState(initial = false)
    val showRelatedVideos by playerPreferences.showRelatedVideos.collectAsState(initial = true)
    val showRelatedCollections by playerPreferences.showRelatedCollections.collectAsState(initial = true)
    val relatedCardStyle by playerPreferences.playerRelatedCardStyle.collectAsState(initial = PlayerRelatedCardStyle.FULL_WIDTH)
    val feedColumns by playerPreferences.homeFeedColumns.collectAsState(initial = HomeFeedColumns.AUTO)
    val deArrowEnabled by playerPreferences.deArrowEnabled.collectAsState(initial = false)
    val tiltFullscreenRotationLocked by playerPreferences.tiltFullscreenRotationLocked.collectAsState(initial = false)
    val fullscreenSidePanelWidth by playerPreferences.fullscreenSidePanelWidth
        .collectAsState(initial = FullscreenSidePanelWidth.DEFAULT)
    val fullscreenStartSize by playerPreferences.fullscreenStartSize.collectAsState(initial = FullscreenPictureSize.FIT)

    return VideoPlayerPreferencesState(
        preferences = playerPreferences,
        videoDelay = videoDelay,
        brightnessSwipeGesturesEnabled = brightnessSwipeGesturesEnabled,
        rememberBrightnessEnabled = rememberBrightnessEnabled,
        rememberedBrightnessLevel = rememberedBrightnessLevel,
        volumeSwipeGesturesEnabled = volumeSwipeGesturesEnabled,
        seekSwipeGesturesEnabled = seekSwipeGesturesEnabled,
        moreVideosSwipeEnabled = moreVideosSwipeEnabled,
        chapterSkipGestureEnabled = chapterSkipGestureEnabled,
        allowVolumeBoost = allowVolumeBoost,
        gestureOverlayStyle = gestureOverlayStyle,
        sbSubmitEnabled = sbSubmitEnabled,
        sbSkipNoticeEnabled = sbSkipNoticeEnabled,
        sbSkipButtonStyle = sbSkipButtonStyle,
        sponsorBlockEnabled = sponsorBlockEnabled,
        doubleTapSeekSeconds = doubleTapSeekSeconds,
        doubleTapSeekZone = doubleTapSeekZone,
        controlsShowDelay = controlsShowDelay,
        seekIndicatorStyle = seekIndicatorStyle,
        longPressPlaybackSpeed = longPressPlaybackSpeed,
        speedSwipeSide = speedSwipeSide,
        speedSwipeStep = speedSwipeStep,
        twoFingerSpeedSwipe = twoFingerSpeedSwipe,
        pinchZoomMode = pinchZoomMode,
        holdSpeedSlide = holdSpeedSlide,
        disableShortsPlayer = disableShortsPlayer,
        showShortsPlayerPrompt = showShortsPlayerPrompt,
        savedSubtitleStyle = savedSubtitleStyle,
        rememberPlaybackSpeed = rememberPlaybackSpeed,
        ambientModeEnabled = ambientModeEnabled,
        sphericalMotionEnabled = sphericalMotionEnabled,
        sphericalDragSpeed = sphericalDragSpeed,
        ambientGlowEnabled = ambientGlowEnabled,
        ambientImmersiveEnabled = ambientImmersiveEnabled,
        ambientImmersiveScrollDim = ambientImmersiveScrollDim,
        ambientGlowInBatterySaver = ambientGlowInBatterySaver,
        ambientResponsive = ambientResponsive,
        adaptivePlayerSizeEnabled = adaptivePlayerSizeEnabled,
        idleProgressBar = idleProgressBar,
        playerScrollAwayEnabled = playerScrollAwayEnabled,
        groupedQualitySelectorEnabled = groupedQualitySelectorEnabled,
        lockModeEnabled = lockModeEnabled,
        commentsEnabled = commentsEnabled,
        preferredSubtitleLanguage = preferredSubtitleLanguage,
        transcriptLanguage = transcriptLanguage,
        commentsPreviewEnabled = commentsPreviewEnabled,
        sidePaneComments = sidePaneComments,
        showRelatedVideos = showRelatedVideos,
        showRelatedCollections = showRelatedCollections,
        relatedCardStyle = relatedCardStyle,
        feedColumns = feedColumns,
        deArrowEnabled = deArrowEnabled,
        tiltFullscreenRotationLocked = tiltFullscreenRotationLocked,
        fullscreenSidePanelWidth = fullscreenSidePanelWidth,
        fullscreenStartSize = fullscreenStartSize,
    )
}
