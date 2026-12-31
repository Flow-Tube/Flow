package io.github.aedev.flow.ui.components.shorts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.shorts.ShortVideoQuality
import io.github.aedev.flow.player.shorts.ShortsCaptionChoice
import io.github.aedev.flow.player.shorts.ShortsCaptionState
import io.github.aedev.flow.player.shorts.ShortsPlayerPool
import io.github.aedev.flow.player.state.SubtitleOption
import io.github.aedev.flow.player.stream.VideoCodecUtils
import io.github.aedev.flow.ui.components.shared.FlowBottomSheet
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSheetHeader
import io.github.aedev.flow.ui.components.shared.FlowSpinner
import io.github.aedev.flow.ui.components.shared.MediaAudioTrackRow
import io.github.aedev.flow.ui.components.shared.MediaPlaybackSpeedPicker
import io.github.aedev.flow.ui.components.shared.audioTrackBitrateLabel
import io.github.aedev.flow.ui.components.shared.audioTrackFallbackLabel
import io.github.aedev.flow.ui.components.shared.defaultSheetExpandedHeight
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import io.github.aedev.flow.ui.components.shared.rememberFlowBottomSheetState
import io.github.aedev.flow.ui.components.videoplayer.settings.PlayerSettingsQualityPage
import io.github.aedev.flow.ui.components.videoplayer.settings.PlayerSettingsSubtitlesPage
import io.github.aedev.flow.ui.components.videoplayer.subtitle.SubtitleCustomizer
import io.github.aedev.flow.ui.screens.player.VideoDelayRoute
import io.github.aedev.flow.ui.screens.player.sharedVideoDelayViewModel
import io.github.aedev.flow.ui.screens.shorts.ShortsViewModel
import kotlinx.coroutines.launch

private val SheetContentVerticalPadding = 12.dp
private val HeaderContentPadding = PaddingValues(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)
private val LoadingPadding = 32.dp
private val EmptyPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)
private const val HEADER_DIVIDER_ALPHA = 0.4f

/**
 * The reel's settings: the same paged sheet the video player uses, one instance whose pages swap in
 * place behind a header with a back arrow. Hosted by the screen beside the pager.
 */
@Composable
internal fun ShortsSettingsSheet(
    short: ShortVideo,
    settings: ShortsReelSettings,
    state: ShortsSettingsSheetState,
    playerPool: ShortsPlayerPool,
    viewModel: ShortsViewModel,
    playerPreferences: PlayerPreferences,
    onWantMore: () -> Unit,
    onNotInterested: () -> Unit,
    onBlockChannel: () -> Unit,
    onDownload: () -> Unit,
    onDescription: () -> Unit,
    onDismiss: () -> Unit,
    expandedHeight: Dp? = null,
    onSheetProgressChange: (Float) -> Unit = {},
    bottomContentPadding: Dp = 0.dp,
) {
    val sheetState = rememberFlowBottomSheetState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val pageIndex = state.targetIndex
    val title =
        when (state.page) {
            ShortsSettingsPage.Main -> stringResource(R.string.cd_more_options)
            ShortsSettingsPage.Quality -> stringResource(R.string.shorts_quality)
            ShortsSettingsPage.Speed -> stringResource(R.string.shorts_playback_speed)
            ShortsSettingsPage.PlaybackMode -> stringResource(R.string.shorts_playback_mode)
            ShortsSettingsPage.Audio -> stringResource(R.string.shorts_audio_track)
            ShortsSettingsPage.VideoDelay -> stringResource(R.string.video_delay)
            ShortsSettingsPage.Captions -> stringResource(R.string.captions)
            ShortsSettingsPage.CaptionStyle -> stringResource(R.string.subtitle_style)
        }
    val backPage =
        when (state.page) {
            ShortsSettingsPage.Main -> null
            ShortsSettingsPage.CaptionStyle -> ShortsSettingsPage.Captions
            else -> ShortsSettingsPage.Main
        }
    val captionState by playerPool.captionState.collectAsState()
    val captions = captionState.takeIf { it.videoId == short.id } ?: ShortsCaptionState()

    fun pickCaption(option: SubtitleOption?) {
        playerPool.selectCaption(option?.url)
        scope.launch { playerPreferences.setShortsCaptions(ShortsCaptionChoice.stored(option)) }
        sheetState.dismiss()
    }

    fun withStreams(block: suspend () -> Unit) {
        if (state.isLoadingStreams) return
        state.isLoadingStreams = true
        scope.launch {
            try {
                block()
            } finally {
                state.isLoadingStreams = false
            }
        }
    }

    fun openQuality() {
        state.page = ShortsSettingsPage.Quality
        if (state.availableQualities.isNotEmpty()) return
        withStreams {
            state.availableQualities = viewModel.availableQualities(short.id)
            val activeFormat = playerPool.ownedPlayer(pageIndex, short.id)?.videoFormat
            val active =
                findActiveShortQuality(
                    qualities = state.availableQualities,
                    currentVideoUrl = playerPool.getVideoUrlForIndex(pageIndex, short.id),
                    activeVideoWidth = activeFormat?.width ?: 0,
                    activeVideoHeight = activeFormat?.height ?: 0,
                    activeCodecKey = activeFormat?.let { VideoCodecUtils.codecKeyFromMimeType(it.fullMimeType()) },
                )
            state.selectedQualityHeight = active?.heightClass ?: -1
            state.selectedQualityUrl = active?.videoUrl
        }
    }

    fun openAudio() {
        state.page = ShortsSettingsPage.Audio
        if (state.availableAudioTracks.isNotEmpty()) return
        withStreams { state.availableAudioTracks = viewModel.availableAudioTracks(short.id) }
    }

    FlowBottomSheet(
        onDismiss = onDismiss,
        state = sheetState,
        expandedHeight = expandedHeight ?: defaultSheetExpandedHeight(),
        dismissOnOutsideTap = true,
        shape = RectangleShape,
        containerColor = MaterialTheme.colorScheme.surface,
        onBack = backPage?.let { page -> { state.page = page } },
        onProgressChange = onSheetProgressChange,
        header = { dragModifier ->
            FlowSheetHeader(
                title = title,
                onClose = { sheetState.dismiss() },
                modifier = dragModifier,
                onBack = backPage?.let { page -> { state.page = page } },
                contentPadding = HeaderContentPadding,
                closeButtonSize = null,
                dividerAlpha = HEADER_DIVIDER_ALPHA,
            )
        },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = SheetContentVerticalPadding, bottom = SheetContentVerticalPadding + bottomContentPadding),
        ) {
            when (state.page) {
                ShortsSettingsPage.Main -> {
                    val videoDelay by sharedVideoDelayViewModel().uiState.collectAsStateWithLifecycle()
                    ShortsSettingsMainPage(
                        settings = settings,
                        onWantMore = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            sheetState.dismiss(onWantMore)
                        },
                        onNotInterested = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            sheetState.dismiss(onNotInterested)
                        },
                        onBlockChannel = {
                            haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                            sheetState.dismiss(onBlockChannel)
                        },
                        onDownload = { sheetState.dismiss(onDownload) },
                        onDescription = { sheetState.dismiss(onDescription) },
                        onQuality = ::openQuality,
                        onSpeed = { state.page = ShortsSettingsPage.Speed },
                        onPlaybackMode = { state.page = ShortsSettingsPage.PlaybackMode },
                        onAudio = ::openAudio,
                        videoDelayMs = videoDelay.menuDelayMs,
                        onVideoDelay = { state.page = ShortsSettingsPage.VideoDelay },
                        captionLabel = captions.selected?.label ?: stringResource(R.string.off),
                        onCaptions = { state.page = ShortsSettingsPage.Captions },
                        onAmbientModeToggle = { enabled -> scope.launch { playerPreferences.setVideoAmbientModeEnabled(enabled) } },
                    )
                }

                ShortsSettingsPage.Quality -> {
                    ShortsQualityPage(
                        state = state,
                        groupedByResolution = settings.groupedQualitySelectorEnabled,
                        onQualitySelected = { quality ->
                            playerPool.reloadWithVideoUrl(pageIndex, short.id, quality.videoUrl, quality.dashManifest)
                            state.selectedQualityHeight = quality.heightClass
                            state.selectedQualityUrl = quality.videoUrl
                            sheetState.dismiss()
                        },
                    )
                }

                ShortsSettingsPage.Speed -> {
                    MediaPlaybackSpeedPicker(
                        currentSpeed = settings.playbackSpeed,
                        sliderEnabled = settings.speedSliderEnabled,
                        customSpeedsEnabled = settings.customSpeedsEnabled,
                        customSpeedPresetsRaw = settings.customSpeedPresetsRaw,
                        onSpeedSelected = playerPool::setBasePlaybackSpeed,
                        onSliderSelectionFinished = { speed -> scope.launch { playerPreferences.setShortsPlaybackSpeed(speed) } },
                        onSpeedRowSelected = { speed ->
                            scope.launch { playerPreferences.setShortsPlaybackSpeed(speed) }
                            sheetState.dismiss()
                        },
                    )
                }

                ShortsSettingsPage.PlaybackMode -> {
                    ShortsPlaybackModePage(
                        mode = settings.playbackMode,
                        seconds = settings.autoScrollSeconds,
                        onMode = { mode -> scope.launch { playerPreferences.setShortsPlaybackMode(mode) } },
                        onSeconds = { seconds -> scope.launch { playerPreferences.setShortsAutoScrollSeconds(seconds) } },
                    )
                }

                ShortsSettingsPage.Audio -> {
                    ShortsAudioPage(
                        state = state,
                        onTrackSelected = { index ->
                            val track = state.availableAudioTracks[index]
                            playerPool.reloadWithAudioUrl(pageIndex, short.id, track.url, track.dashManifest, track.loudnessGainDb)
                            state.selectedAudioIndex = index
                            sheetState.dismiss()
                        },
                    )
                }

                ShortsSettingsPage.VideoDelay -> {
                    VideoDelayRoute()
                }

                ShortsSettingsPage.Captions -> {
                    ShortsCaptionsPage(
                        captions = captions,
                        onPick = ::pickCaption,
                        onStyle = { state.page = ShortsSettingsPage.CaptionStyle },
                    )
                }

                ShortsSettingsPage.CaptionStyle -> {
                    SubtitleCustomizer(
                        currentStyle = settings.subtitleStyle,
                        onStyleChange = { style -> scope.launch { playerPreferences.setSubtitleStyle(style) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShortsCaptionsPage(
    captions: ShortsCaptionState,
    onPick: (SubtitleOption?) -> Unit,
    onStyle: () -> Unit,
) {
    if (captions.options.isEmpty()) {
        Text(
            text = stringResource(R.string.shorts_no_captions),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(EmptyPadding),
        )
    }
    PlayerSettingsSubtitlesPage(
        availableSubtitles = captions.options,
        selectedSubtitleUrl = captions.selected?.url,
        subtitlesEnabled = captions.selected != null,
        onSubtitleSelected = { index -> onPick(captions.options[index]) },
        onDisableSubtitles = { onPick(null) },
        onShowStyleCustomizer = onStyle,
    )
}

@Composable
private fun ShortsQualityPage(
    state: ShortsSettingsSheetState,
    groupedByResolution: Boolean,
    onQualitySelected: (ShortVideoQuality) -> Unit,
) {
    if (state.isLoadingStreams) {
        SheetLoading()
        return
    }
    val qualities = state.availableQualities
    val options = remember(qualities) { qualities.map(ShortVideoQuality::toQualityOption) }
    val selectedKey = state.selectedQualityUrl ?: qualities.firstOrNull { it.heightClass == state.selectedQualityHeight }?.videoUrl
    PlayerSettingsQualityPage(
        availableQualities = options,
        currentQuality = -1,
        currentQualityKey = selectedKey,
        useGroupedQualitySelector = groupedByResolution,
        onQualitySelected = { option -> qualities.firstOrNull { it.videoUrl == option.streamKey }?.let(onQualitySelected) },
    )
}

@Composable
private fun ShortsAudioPage(
    state: ShortsSettingsSheetState,
    onTrackSelected: (Int) -> Unit,
) {
    if (state.isLoadingStreams) {
        SheetLoading()
        return
    }
    val tracks = state.availableAudioTracks
    if (tracks.isEmpty()) {
        Text(
            text = stringResource(R.string.shorts_no_audio_tracks),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(EmptyPadding),
        )
        return
    }
    FlowRowGroup {
        tracks.forEachIndexed { index, track ->
            MediaAudioTrackRow(
                label = track.label.ifBlank { audioTrackFallbackLabel(index) },
                supportingText = audioTrackBitrateLabel(track.bitrate),
                selected = index == state.selectedAudioIndex,
                shape = flowRowGroupShape(index, tracks.size),
                onClick = { onTrackSelected(index) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SheetLoading() {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(LoadingPadding),
        contentAlignment = Alignment.Center,
    ) {
        FlowSpinner()
    }
}

/** The MIME string the codec helpers expect, rebuilt from the halves Media3 keeps apart. */
private fun androidx.media3.common.Format.fullMimeType(): String =
    buildString {
        append(sampleMimeType.orEmpty())
        codecs?.takeIf { it.isNotBlank() }?.let { codecs ->
            append("; codecs=\"")
            append(codecs)
            append('"')
        }
    }
