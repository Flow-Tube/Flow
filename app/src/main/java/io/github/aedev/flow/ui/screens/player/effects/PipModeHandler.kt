package io.github.aedev.flow.ui.screens.player.effects

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.player.BackgroundPlaybackPolicy
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.player.PictureInPictureHelper
import io.github.aedev.flow.player.PipStop
import io.github.aedev.flow.player.VideoSessionControls
import io.github.aedev.flow.player.videoHandlesPipNext
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel

private const val TAG = "PipModeHandler"

/**
 * Effect to register PiP broadcast receiver for play/pause controls
 */
@Composable
private fun PipBroadcastReceiverEffect(
    context: Context,
    onNext: () -> Unit,
    onBackground: () -> Unit,
    onRetry: () -> Unit,
) {
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnBackground by rememberUpdatedState(onBackground)
    val currentOnRetry by rememberUpdatedState(onRetry)
    DisposableEffect(Unit) {
        val receiver =
            PictureInPictureHelper.createPipActionReceiver(
                onPlay = { EnhancedPlayerManager.getInstance().play() },
                onPause = { EnhancedPlayerManager.getInstance().pause() },
                onNext = { if (videoHandlesPipNext(PictureInPictureHelper.shortsNavigation)) currentOnNext() },
                onClose = {
                    GlobalPlayerState.requestDismiss()
                    EnhancedPlayerManager.getInstance().stop()
                    EnhancedPlayerManager.getInstance().stopBackgroundService()
                },
                onBackground = { currentOnBackground() },
                onReplay = { EnhancedPlayerManager.getInstance().replay() },
                onRetry = { currentOnRetry() },
                onSeek = ::seekFromPip,
            )

        ContextCompat.registerReceiver(
            context,
            receiver,
            PictureInPictureHelper.getPipIntentFilter(),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to unregister PiP receiver", e)
            }
        }
    }
}

private fun seekFromPip(forward: Boolean) {
    val manager = EnhancedPlayerManager.getInstance()
    val player = manager.getPlayer() ?: return
    val stepMs = (PictureInPictureHelper.videoSeekSeconds ?: return) * 1_000L
    val target = VideoSessionControls.seekTarget(player.currentPosition, if (forward) stepMs else -stepMs, player.duration)
    if (player.isCurrentMediaItemLive) manager.seekToLiveTimeline(target) else manager.seekTo(target)
}

/**
 * Effect to update PiP params when playback state changes
 */
@Composable
private fun PipParamsUpdateEffect(
    isPlaying: Boolean,
    autoPipEnabled: Boolean,
    isBackgroundPlaybackMode: Boolean,
    videoAspectRatio: Float,
    hasNext: Boolean,
    stop: PipStop?,
    seekSeconds: Int?,
    activity: Activity?,
) {
    LaunchedEffect(isPlaying, autoPipEnabled, isBackgroundPlaybackMode, videoAspectRatio, hasNext, stop, seekSeconds) {
        val buttonsChanged =
            PictureInPictureHelper.videoHasNext != hasNext || PictureInPictureHelper.videoSeekSeconds != seekSeconds
        PictureInPictureHelper.setVideoSeekSeconds(seekSeconds)
        PictureInPictureHelper.setVideoHasNext(hasNext)
        PictureInPictureHelper.setVideoStop(stop)
        // Related videos landing for a video behind Shorts must not overwrite the Shorts window's buttons.
        if (buttonsChanged && !videoHandlesPipNext(PictureInPictureHelper.shortsNavigation)) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
            val autoEnterEnabled =
                BackgroundPlaybackPolicy.shouldEnterAutoPip(
                    autoPipEnabled = autoPipEnabled,
                    isVideoPlaying = isPlaying,
                    explicitBackgroundPlaybackActive = GlobalPlayerState.isExplicitBackgroundPlaybackActive.value,
                    soundOnlyBackground = isBackgroundPlaybackMode,
                )
            PictureInPictureHelper.updatePipParams(
                activity = activity,
                aspectRatio = videoAspectRatio,
                isPlaying = isPlaying,
                autoEnterEnabled = autoEnterEnabled,
                offerBackground = true,
            )
        }
    }

    DisposableEffect(activity) {
        onDispose {
            PictureInPictureHelper.setVideoHasNext(false)
            PictureInPictureHelper.setVideoStop(null)
            PictureInPictureHelper.setVideoSeekSeconds(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                PictureInPictureHelper.updatePipParams(
                    activity = activity,
                    aspectRatio = videoAspectRatio,
                    isPlaying = false,
                    autoEnterEnabled = false,
                )
            }
        }
    }
}

/**
 * Collects PiP preferences from DataStore
 */
@Composable
internal fun rememberPipPreferences(context: Context): PipPreferences {
    val preferences = remember(context) { PlayerPreferences(context) }
    val autoPipEnabled by preferences.autoPipEnabled.collectAsStateWithLifecycle(initialValue = false)
    val manualPipButtonEnabled by preferences.manualPipButtonEnabled.collectAsStateWithLifecycle(initialValue = true)

    val seekButtons by preferences.pipSeekButtons.collectAsStateWithLifecycle(initialValue = false)
    val doubleTapSeconds by preferences.doubleTapSeekSeconds.collectAsStateWithLifecycle(
        initialValue = VideoSessionControls.DEFAULT_SEEK_STEP_SECONDS,
    )

    return PipPreferences(
        autoPipEnabled = autoPipEnabled,
        manualPipButtonEnabled = manualPipButtonEnabled,
        seekSeconds = VideoSessionControls.seekStepSeconds(seekButtons, doubleTapSeconds),
    )
}

/**
 * Data class holding PiP preferences
 */
internal data class PipPreferences(
    val autoPipEnabled: Boolean,
    val manualPipButtonEnabled: Boolean,
    val seekSeconds: Int?,
)

/**
 * All-in-one composable that sets up all PiP-related effects
 */
@Composable
internal fun SetupPipEffects(
    context: Context,
    activity: Activity?,
    isPlaying: Boolean,
    isBackgroundPlaybackMode: Boolean,
    videoAspectRatio: Float,
    pipPreferences: PipPreferences,
    hasNext: Boolean,
    stop: PipStop?,
    playerViewModel: VideoPlayerViewModel,
) {
    // Register broadcast receiver
    PipBroadcastReceiverEffect(
        context = context,
        onNext = { playerViewModel.playNext() },
        // Sending the task back closes the window, as Close does; finish() left it open on HyperOS (#2785).
        onBackground = {
            playerViewModel.startBackgroundPlayback()
            activity?.moveTaskToBack(false)
        },
        onRetry = { playerViewModel.retryLoadVideo() },
    )

    // Update PiP params
    PipParamsUpdateEffect(
        isPlaying = isPlaying,
        autoPipEnabled = pipPreferences.autoPipEnabled,
        isBackgroundPlaybackMode = isBackgroundPlaybackMode,
        videoAspectRatio = videoAspectRatio,
        hasNext = hasNext,
        stop = stop,
        seekSeconds = pipPreferences.seekSeconds,
        activity = activity,
    )
}
