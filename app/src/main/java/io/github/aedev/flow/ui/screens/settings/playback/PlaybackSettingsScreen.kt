package io.github.aedev.flow.ui.screens.settings.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.SpeedSwipeSide
import io.github.aedev.flow.notification.BackgroundWorkPolicy
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.SettingsTarget

/** The pickers Player & playback opens over itself. */
internal enum class PlaybackDialog {
    AUTOPLAY_COUNTDOWN,
    LONG_PRESS_SPEED,
    DOUBLE_TAP_SEEK,
    SEEK_ZONE_WIDTH,
    CONTROLS_SHOW_DELAY,
    SPEED_SWIPE_SIDE,
    SPEED_SWIPE_STEP,
    PINCH_ZOOM,
    VIDEO_DELAY,
    AUDIO_LANGUAGE,
    SUBTITLE_LANGUAGE,
    SHORTS_MODE,
    LYRICS,
    WATCH_ACTIONS,
    CROSSFADE_DURATION,
    CROSSFADE_CURVE,
    PAUSE_FADE_DURATION,
    SEEK_CROSSFADE_DURATION,
    TRACK_GAP,
    AUDIO_BAR_TAP,
    SHEET_SPEED,
    SEEK_BAR_DRAG,
    MUSIC_VIDEO_QUALITY,
    COMMENT_PROFILE_TAP,
    VIDEO_NOTIFICATION_BUTTONS,
    MUSIC_NOTIFICATION_BUTTONS,
}

/**
 * What the players do: autoplay, speeds, gestures, the buttons on the player, captions, the watch
 * page, the Shorts player and music. How the players look is Appearance › Player appearance.
 */
@Composable
internal fun PlaybackSettingsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    onNavigate: (SettingsTarget) -> Unit,
    viewModel: PlaybackSettingsViewModel = hiltViewModel(),
) {
    val loopAll by viewModel.loopAll.collectAsStateWithLifecycle()
    val customSpeeds by viewModel.customSpeeds.collectAsStateWithLifecycle()
    val doubleTapSeek by viewModel.doubleTapSeek.collectAsStateWithLifecycle()
    val speedSwipeSide by viewModel.speedSwipeSide.collectAsStateWithLifecycle()
    val musicSpeedSwipe by viewModel.musicSpeedSwipe.collectAsStateWithLifecycle()
    val twoFingerSpeedSwipe by viewModel.twoFingerSpeedSwipe.collectAsStateWithLifecycle()
    val holdSpeedSlide by viewModel.holdSpeedSlide.collectAsStateWithLifecycle()
    val longPressSpeed by viewModel.longPressSpeed.collectAsStateWithLifecycle()
    val comments by viewModel.comments.collectAsStateWithLifecycle()
    val commentGifs by viewModel.commentGifs.collectAsStateWithLifecycle()
    val liveChat by viewModel.liveChat.collectAsStateWithLifecycle()
    val shortsContent by viewModel.shortsContent.collectAsStateWithLifecycle()
    val disableShortsPlayer by viewModel.disableShortsPlayer.collectAsStateWithLifecycle()
    val crossfadeEnabled by viewModel.crossfadeEnabled.collectAsStateWithLifecycle()
    val pauseFadeEnabled by viewModel.pauseFadeEnabled.collectAsStateWithLifecycle()
    val seekCrossfadeEnabled by viewModel.seekCrossfadeEnabled.collectAsStateWithLifecycle()
    val trackGapMs by viewModel.trackGapMs.collectAsStateWithLifecycle()
    val lyricsOnLockScreen by viewModel.lyricsOnLockScreen.collectAsStateWithLifecycle()
    val musicVideoSwitch by viewModel.musicVideoSwitch.collectAsStateWithLifecycle()
    val lyricsOnLockScreenDelayMs by viewModel.lyricsOnLockScreenDelayMs.collectAsStateWithLifecycle()
    val resumeRewindSeconds by viewModel.resumeRewindSeconds.collectAsStateWithLifecycle()
    val resumeRewindMinPauseSeconds by viewModel.resumeRewindMinPauseSeconds.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<PlaybackDialog?>(null) }
    val context = LocalContext.current
    var backgroundAllowed by remember { mutableStateOf(BackgroundWorkPolicy.isBackgroundWorkUnrestricted(context)) }
    LifecycleResumeEffect(Unit) {
        backgroundAllowed = BackgroundWorkPolicy.isBackgroundWorkUnrestricted(context)
        onPauseOrDispose { }
    }

    SettingsPage(
        title = stringResource(R.string.settings_playback_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        playbackSections(
            viewModel = viewModel,
            state =
                PlaybackStructure(
                    loopAll,
                    customSpeeds,
                    doubleTapSeek > 0,
                    speedSwipeSide,
                    musicSpeedSwipe,
                    comments,
                    commentGifs,
                    liveChat,
                    shortsContent,
                    disableShortsPlayer,
                    backgroundRestricted = !backgroundAllowed,
                    crossfadeEnabled = crossfadeEnabled,
                    pauseFadeEnabled = pauseFadeEnabled,
                    seekCrossfadeEnabled = seekCrossfadeEnabled,
                    trackGapOn = trackGapMs > 0,
                    lyricsOnLockScreen = lyricsOnLockScreen,
                    musicVideoSwitch = musicVideoSwitch,
                    lyricsOnLockScreenDelayMs = lyricsOnLockScreenDelayMs,
                    twoFingerSpeedSwipe = twoFingerSpeedSwipe,
                    holdSpeedSlide = holdSpeedSlide,
                    holdSpeedOn = longPressSpeed > 0f,
                    resumeRewindSeconds = resumeRewindSeconds,
                    resumeRewindMinPauseSeconds = resumeRewindMinPauseSeconds,
                ),
            openDialog = { dialog = it },
            onNavigate = onNavigate,
            onAllowBackground = { BackgroundWorkPolicy.requestUnrestrictedBackgroundWork(context) },
        )
    }

    dialog?.let { open ->
        PlaybackDialogs(dialog = open, viewModel = viewModel, onDismiss = { dialog = null })
    }
}

/** The values that decide which rows exist or are enabled; every other row reads its own state. */
internal data class PlaybackStructure(
    val loopAll: Boolean,
    val customSpeeds: Boolean,
    val doubleTapSeek: Boolean,
    val speedSwipeSide: SpeedSwipeSide,
    val musicSpeedSwipe: Boolean,
    val comments: Boolean,
    val commentGifs: Boolean,
    val liveChat: Boolean,
    val shortsContent: Boolean,
    val disableShortsPlayer: Boolean,
    val backgroundRestricted: Boolean,
    val crossfadeEnabled: Boolean,
    val pauseFadeEnabled: Boolean,
    val seekCrossfadeEnabled: Boolean,
    val trackGapOn: Boolean,
    val lyricsOnLockScreen: Boolean,
    val musicVideoSwitch: Boolean,
    val lyricsOnLockScreenDelayMs: Int,
    val twoFingerSpeedSwipe: Boolean,
    val holdSpeedSlide: Boolean,
    val holdSpeedOn: Boolean,
    val resumeRewindSeconds: Int,
    val resumeRewindMinPauseSeconds: Int,
)
