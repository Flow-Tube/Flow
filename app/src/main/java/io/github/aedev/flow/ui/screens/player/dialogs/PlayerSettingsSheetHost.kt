package io.github.aedev.flow.ui.screens.player.dialogs

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.DEFAULT_SPHERICAL_DRAG_SPEED
import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.player.PictureInPictureHelper
import io.github.aedev.flow.player.dlna.DlnaCastManager
import io.github.aedev.flow.player.state.EnhancedPlayerState
import io.github.aedev.flow.player.stream.StreamSizeEstimator
import io.github.aedev.flow.player.stream.VideoAudioQuality
import io.github.aedev.flow.ui.components.videoplayer.settings.SettingsMenuDialog
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.saveChosenPlaybackSpeed
import io.github.aedev.flow.ui.screens.player.saveVideoFrame
import io.github.aedev.flow.ui.screens.player.state.PlayerResizeMode
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.PlayerSheet
import io.github.aedev.flow.ui.screens.player.state.SubtitleSelection
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.github.aedev.flow.ui.screens.player.state.canStreamLocalCopyOnline
import io.github.aedev.flow.utils.NetworkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The single wiring of the player settings sheet. Both the bottom-sheet slot over the portrait
 * player and the landscape fullscreen side panel render it; [asSidePanel] is the only thing that
 * separates the two, alongside the height each has to fill.
 *
 * @param pipAspectRatio aspect ratio to hand the PiP request, or null to let the helper pick one.
 */
@Composable
internal fun PlayerSettingsSheetHost(
    screenState: PlayerScreenState,
    playerState: EnhancedPlayerState,
    uiState: VideoPlayerUiState,
    viewModel: VideoPlayerViewModel,
    playerPreferences: PlayerPreferences,
    videoDelayMs: Int?,
    scope: CoroutineScope,
    rememberPlaybackSpeed: Boolean,
    ambientModeEnabled: Boolean,
    ambientGlowEnabled: Boolean?,
    groupedQualitySelectorEnabled: Boolean,
    rememberSubtitleLanguage: (String) -> Unit,
    asSidePanel: Boolean,
    expandedHeight: Dp?,
    onDismiss: () -> Unit,
    collapsedHeight: Dp = 0.dp,
    pipAspectRatio: Float? = null,
    onSheetProgressChange: (Float) -> Unit = {},
) {
    val context = LocalContext.current
    val playerManager = EnhancedPlayerManager.getInstance()
    val sponsorSegments by playerManager.sponsorSegments.collectAsState()
    val sponsorBlockOffForVideo by playerManager.sponsorBlockOffForVideo.collectAsState()
    val sponsorBlockEnabled by playerPreferences.sponsorBlockEnabled.collectAsState(initial = false)
    val sphericalMotion by playerPreferences.sphericalMotionEnabled.collectAsState(initial = true)
    val sphericalDragSpeed by playerPreferences.sphericalDragSpeed.collectAsState(initial = DEFAULT_SPHERICAL_DRAG_SPEED)
    val qualitySizesEnabled by playerPreferences.qualitySizesEnabled.collectAsState(initial = false)
    val videoAudioQuality by playerPreferences.videoAudioQuality.collectAsState(initial = MusicAudioQuality.HIGH)
    val streamSizes =
        remember(uiState.streamSizes, uiState.innerTubeAudioFormats, videoAudioQuality) {
            uiState.sizesAtAudioQuality(videoAudioQuality.resolve(NetworkState.isOnWifi(context)))
        }
    val videoNotesEnabled by viewModel.videoNotesEnabled.collectAsState()
    val soundOnly by GlobalPlayerState.isVideoSoundOnly.collectAsState()
    val subtitleFilePicker =
        rememberLauncherForActivityResult(OpenSubtitleFile()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                if (!viewModel.addSubtitleFile(uri)) {
                    Toast.makeText(context, R.string.subtitle_add_file_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }

    SettingsMenuDialog(
        playerState = playerState,
        autoplayEnabled = uiState.autoplayEnabled,
        highFrameRateHidden = uiState.highFrameRateHidden,
        videoDelayMs = videoDelayMs,
        subtitlesEnabled = playerState.selectedSubtitleUrl != null,
        initialPage = screenState.settingsPage,
        onDismiss = onDismiss,
        onQualitySelected = { option ->
            EnhancedPlayerManager.getInstance().switchQuality(option)
            scope.launch { playerPreferences.rememberPickedQuality(option.height, NetworkState.isOnWifi(context)) }
        },
        onAudioTrackSelected = { index ->
            EnhancedPlayerManager.getInstance().switchAudioTrack(index)
            SubtitleSelection
                .subtitleFollowingAudio(
                    subtitles = playerState.availableSubtitles,
                    audioLanguage = playerState.availableAudioTracks.getOrNull(index)?.language,
                    selectedUrl = playerState.selectedSubtitleUrl,
                )?.let { subtitleIndex ->
                    SubtitleSelection.applyAt(
                        subtitles = playerState.availableSubtitles,
                        index = subtitleIndex,
                        rememberLanguage = rememberSubtitleLanguage,
                    )
                }
        },
        onSpeedSelected = { speed ->
            EnhancedPlayerManager.getInstance().setPlaybackSpeed(speed)
            screenState.normalSpeed = speed
            scope.saveChosenPlaybackSpeed(
                playerPreferences = playerPreferences,
                speed = speed,
                rememberPlaybackSpeed = rememberPlaybackSpeed,
                channelId = uiState.cachedVideo?.channelId,
            )
        },
        selectedSubtitleUrl = playerState.selectedSubtitleUrl,
        onSubtitleSelected = { index ->
            SubtitleSelection.applyAt(
                subtitles = playerState.availableSubtitles,
                index = index,
                rememberLanguage = rememberSubtitleLanguage,
            )
        },
        onDisableSubtitles = { SubtitleSelection.disable() },
        onSubtitleOffsetChange = viewModel::setSubtitleOffset,
        onAddSubtitleFile =
            {
                scope.launch { subtitleFilePicker.launch(viewModel.subtitleFolder()) }
                Unit
            }.takeIf { uiState.localFilePath != null },
        onAutoplayToggle = { viewModel.toggleAutoplay(it) },
        onSkipSilenceToggle = { viewModel.toggleSkipSilence(it) },
        onVolumeNormalizationToggle = { viewModel.toggleVolumeNormalization(it) },
        onStableVolumeToggle = { scope.launch { playerPreferences.setVideoStableVolume(it) } },
        subtitleStyle = screenState.subtitleStyle,
        onSubtitleStyleChange = { style ->
            screenState.subtitleStyle = style
            scope.launch { playerPreferences.setSubtitleStyle(style) }
        },
        onLoopToggle = { viewModel.toggleLoop(it) },
        ambientModeEnabled = ambientModeEnabled,
        onAmbientModeToggle = { scope.launch { playerPreferences.setVideoAmbientModeEnabled(it) } },
        ambientGlowEnabled = ambientGlowEnabled,
        onAmbientGlowToggle = { scope.launch { playerPreferences.setVideoAmbientGlowEnabled(it) } },
        zoomToFillEnabled =
            (screenState.resizeModeOnScreen == PlayerResizeMode.ZOOM).takeIf { screenState.isFullscreen && !playerState.showsSpherical },
        onZoomToFillToggle = { zoom -> screenState.resizeModeOverride = if (zoom) PlayerResizeMode.ZOOM else PlayerResizeMode.FIT },
        sphericalViewEnabled = playerState.showsSpherical,
        onSphericalViewToggle = playerManager::setSphericalView,
        sphericalMotionEnabled = sphericalMotion.takeIf { playerState.showsSpherical },
        onSphericalMotionToggle = { scope.launch { playerPreferences.setSphericalMotionEnabled(it) } },
        sphericalDragSpeed = sphericalDragSpeed.takeIf { playerState.showsSpherical },
        onSphericalDragSpeedSelected = { scope.launch { playerPreferences.setSphericalDragSpeed(it) } },
        onStatsForNerds = { screenState.showStatsForNerds = true },
        onCastClick = {
            DlnaCastManager.startDiscovery(context)
            screenState.open(PlayerSheet.Dlna)
        },
        onOpenInPlayer =
            uiState.cachedVideo
                ?.takeIf { !it.isShort && !it.isLive && !playerState.isLive }
                ?.let { video -> { viewModel.openInExternalPlayer(video.id, video.title, isShort = false, isLive = false) } },
        onPipClick = {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                PictureInPictureHelper.isPlayerPopupSupported(context)
            ) {
                onDismiss()
                PictureInPictureHelper.requestPlayerPipMode(
                    activity = context as ComponentActivity,
                    aspectRatio = pipAspectRatio ?: PictureInPictureHelper.currentVideoAspectRatio,
                    isPlaying = playerState.isPlaying,
                )
            }
        },
        onSleepTimerClick = { screenState.open(PlayerSheet.SleepTimer) },
        sponsorBlockSegmentCount = if (sponsorBlockEnabled) sponsorSegments.count { it.endTime > it.startTime } else 0,
        sponsorBlockOffForVideo = sponsorBlockOffForVideo,
        onSponsorBlockToggle = playerManager::setSponsorBlockOffForVideo,
        notePositionMs = screenState.currentPosition.takeIf { videoNotesEnabled && !playerState.isLive },
        onAddNote = { screenState.open(PlayerSheet.Note) },
        onSaveFrame =
            { scope.saveVideoFrame(context, screenState.videoFrames, uiState.cachedVideo?.title) }
                .takeIf { !playerState.showsSpherical && !soundOnly },
        expandedHeight = expandedHeight,
        collapsedHeight = collapsedHeight,
        enableVerticalDismiss = !asSidePanel,
        useGroupedQualitySelector = groupedQualitySelectorEnabled,
        streamSizes = if (qualitySizesEnabled && uiState.localFilePath == null) streamSizes else emptyMap(),
        onStreamOnline = viewModel::streamOnline.takeIf { uiState.canStreamLocalCopyOnline(NetworkState.isOnline(context)) },
        onSheetProgressChange = onSheetProgressChange,
        modifier = if (asSidePanel) Modifier.fillMaxSize() else Modifier,
    )
}

/** What playing takes with the chosen sound; [VideoPlayerUiState.streamSizes] counts the best, as downloads do. */
private fun VideoPlayerUiState.sizesAtAudioQuality(quality: MusicAudioQuality): Map<String, Long> =
    if (quality == MusicAudioQuality.HIGH) {
        streamSizes
    } else {
        StreamSizeEstimator.fromInnerTubeFormats(
            innerTubeVideoFormats,
            VideoAudioQuality.formats(innerTubeAudioFormats, quality),
            (cachedVideo?.duration ?: 0) * 1_000L,
        )
    }

/**
 * The system file picker, opening in the given folder. Subtitle files have no reliable MIME type, so
 * every file is offered and the extension decides.
 */
private class OpenSubtitleFile : ActivityResultContract<Uri?, Uri?>() {
    private val openDocument = ActivityResultContracts.OpenDocument()

    override fun createIntent(
        context: Context,
        input: Uri?,
    ): Intent =
        openDocument.createIntent(context, arrayOf("*/*")).apply {
            input?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) }
        }

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): Uri? = openDocument.parseResult(resultCode, intent)
}
