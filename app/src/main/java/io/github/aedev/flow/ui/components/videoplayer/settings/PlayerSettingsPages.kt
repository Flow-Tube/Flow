package io.github.aedev.flow.ui.components.videoplayer.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.AvTimer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.SPHERICAL_DRAG_SPEEDS
import io.github.aedev.flow.player.AudioTrackOption
import io.github.aedev.flow.player.QualityOption
import io.github.aedev.flow.player.SubtitleOption
import io.github.aedev.flow.player.state.SubtitleOrigin
import io.github.aedev.flow.player.stream.VideoCodecUtils
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowRowGroup
import io.github.aedev.flow.ui.components.shared.FlowSectionHeader
import io.github.aedev.flow.ui.components.shared.FlowSelectionRow
import io.github.aedev.flow.ui.components.shared.MediaAudioTrackRow
import io.github.aedev.flow.ui.components.shared.MediaPlaybackSpeedPicker
import io.github.aedev.flow.ui.components.shared.MediaQualitySelectorContent
import io.github.aedev.flow.ui.components.shared.MediaQualitySelectorOption
import io.github.aedev.flow.ui.components.shared.approxDownloadSizeLabel
import io.github.aedev.flow.ui.components.shared.audioTrackFallbackLabel
import io.github.aedev.flow.ui.components.shared.flowRowGroupShape
import io.github.aedev.flow.ui.components.shared.playbackSpeedLabel

@Composable
internal fun PlayerSettingsQualityPage(
    availableQualities: List<QualityOption>,
    currentQuality: Int,
    currentQualityKey: String?,
    useGroupedQualitySelector: Boolean,
    onQualitySelected: (QualityOption) -> Unit,
    highFrameRateHidden: Boolean = false,
    streamSizes: Map<String, Long> = emptyMap(),
    onStreamOnline: (() -> Unit)? = null,
) {
    val autoLabel = stringResource(R.string.quality_auto)
    val hdrLabel = stringResource(R.string.download_quality_hdr)
    val selectorOptions =
        availableQualities.map { quality ->
            MediaQualitySelectorOption(
                item = quality,
                height = quality.height,
                supportingText = approxDownloadSizeLabel(streamSizes[VideoCodecUtils.streamSizeKey(quality.height, quality.codecKey)]),
                label = if (quality.height == 0) autoLabel else quality.displayLabel().withHdr(quality, hdrLabel),
                codecKey = quality.codecKey,
                codecLabel =
                    quality.codecKey
                        .takeIf { it.isNotBlank() }
                        ?.let(VideoCodecUtils::codecLabelFromKey)
                        ?.withHdr(quality, hdrLabel)
                        .orEmpty(),
                selected = quality.isSelected(currentQuality, currentQualityKey),
            )
        }

    MediaQualitySelectorContent(
        options = selectorOptions,
        groupedByResolution = useGroupedQualitySelector,
        onOptionSelected = onQualitySelected,
    )
    if (highFrameRateHidden) {
        Text(
            text = stringResource(R.string.quality_high_frame_rate_hidden),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = FooterHorizontalPadding, vertical = FooterVerticalPadding),
        )
    }
    if (onStreamOnline != null) {
        Spacer(modifier = Modifier.height(SubtitleStyleRowSpacing))
        FlowRowGroup {
            FlowNavRow(
                title = stringResource(R.string.quality_stream_online),
                supportingText = stringResource(R.string.quality_stream_online_summary),
                leadingIcon = Icons.Filled.Cloud,
                showChevron = false,
                shape = flowRowGroupShape(0, 1),
                onClick = onStreamOnline,
            )
        }
    }
}

private val FooterHorizontalPadding = 24.dp
private val FooterVerticalPadding = 12.dp

private fun QualityOption.displayLabel(): String = label.takeIf { it.isNotBlank() } ?: "${height}p"

private fun String.withHdr(
    quality: QualityOption,
    hdrLabel: String,
): String = if (quality.isHdr) "$this $hdrLabel" else this

private fun QualityOption.isSelected(
    currentQuality: Int,
    currentQualityKey: String?,
): Boolean =
    if (height == 0) {
        currentQuality == 0
    } else {
        streamKey != null && streamKey == currentQualityKey
    }

@Composable
internal fun PlayerSettingsSpeedPage(
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
    onSpeedSelectionFinished: () -> Unit,
) {
    val context = LocalContext.current
    val playerPrefs =
        remember {
            io.github.aedev.flow.data.local
                .PlayerPreferences(context)
        }
    val customSpeedsEnabled by playerPrefs.customSpeedsEnabled.collectAsState(initial = false)
    val customSpeedPresetsRaw by playerPrefs.customSpeedPresets.collectAsState(initial = "")
    val speedSliderEnabled by playerPrefs.speedSliderEnabled.collectAsState(initial = false)

    MediaPlaybackSpeedPicker(
        currentSpeed = currentSpeed,
        sliderEnabled = speedSliderEnabled,
        customSpeedsEnabled = customSpeedsEnabled,
        customSpeedPresetsRaw = customSpeedPresetsRaw,
        onSpeedSelected = onSpeedSelected,
        onSpeedRowSelected = { onSpeedSelectionFinished() },
    )
}

@Composable
internal fun PlayerSettingsSphericalDragSpeedPage(
    currentSpeed: Float,
    onSpeedSelected: (Float) -> Unit,
) {
    FlowRowGroup {
        SPHERICAL_DRAG_SPEEDS.forEachIndexed { index, speed ->
            FlowSelectionRow(
                title = playbackSpeedLabel(speed),
                selected = speed == currentSpeed,
                shape = flowRowGroupShape(index, SPHERICAL_DRAG_SPEEDS.size),
                onClick = { onSpeedSelected(speed) },
            )
        }
    }
}

@Composable
internal fun PlayerSettingsAudioGroup(
    title: String,
    onAudio: () -> Unit,
    delayMs: Int?,
    onVideoDelay: () -> Unit,
    selectedTrack: String? = null,
) {
    FlowSectionHeader(stringResource(R.string.audio_settings_title))
    FlowRowGroup {
        FlowNavRow(
            leadingIcon = Icons.Filled.AudioFile,
            title = title,
            trailingText = selectedTrack,
            shape = flowRowGroupShape(0, if (delayMs == null) 1 else 2),
            onClick = onAudio,
        )
        delayMs?.let { milliseconds ->
            FlowNavRow(
                leadingIcon = Icons.Rounded.AvTimer,
                title = stringResource(R.string.video_delay),
                trailingText = stringResource(R.string.settings_milliseconds_value, milliseconds.toString()),
                shape = flowRowGroupShape(1, 2),
                onClick = onVideoDelay,
            )
        }
    }
}

@Composable
internal fun PlayerSettingsAudioPage(
    availableAudioTracks: List<AudioTrackOption>,
    currentAudioTrack: Int,
    onTrackSelected: (Int) -> Unit,
) {
    FlowRowGroup {
        availableAudioTracks.forEachIndexed { index, track ->
            val label = audioTrackDisplayLabel(track, index)
            MediaAudioTrackRow(
                label = label,
                supportingText =
                    if (track.isSupported) {
                        track.language.takeIf { it.isNotBlank() && it != label }
                    } else {
                        stringResource(R.string.audio_track_unsupported)
                    },
                selected = index == currentAudioTrack && track.isSupported,
                enabled = track.isSupported,
                shape = flowRowGroupShape(index, availableAudioTracks.size),
                onClick = { onTrackSelected(index) },
            )
        }
    }
}

@Composable
internal fun PlayerSettingsSubtitlesPage(
    availableSubtitles: List<SubtitleOption>,
    selectedSubtitleUrl: String?,
    subtitlesEnabled: Boolean,
    onSubtitleSelected: (Int) -> Unit,
    onDisableSubtitles: () -> Unit,
    onShowStyleCustomizer: () -> Unit,
    onAddSubtitleFile: (() -> Unit)? = null,
    subtitleOffsetMs: Long = 0L,
    onSubtitleOffsetChange: ((Long) -> Unit)? = null,
) {
    val rowCount = availableSubtitles.size + 1
    FlowRowGroup {
        FlowSelectionRow(
            title = stringResource(R.string.off),
            selected = !subtitlesEnabled,
            shape = flowRowGroupShape(0, rowCount),
            onClick = onDisableSubtitles,
        )
        availableSubtitles.forEachIndexed { index, subtitle ->
            FlowSelectionRow(
                title = subtitleRowTitle(subtitle, index),
                supportingText =
                    when (subtitle.origin) {
                        SubtitleOrigin.FILE -> {
                            subtitle.detail?.takeIf { it != subtitle.label }
                                ?: stringResource(R.string.subtitle_origin_file)
                        }

                        SubtitleOrigin.EMBEDDED -> {
                            stringResource(R.string.subtitle_origin_embedded)
                        }

                        SubtitleOrigin.ONLINE -> {
                            subtitle.language.takeIf { it.isNotBlank() }
                        }
                    },
                selected = subtitle.url == selectedSubtitleUrl && subtitlesEnabled,
                shape = flowRowGroupShape(index + 1, rowCount),
                onClick = { onSubtitleSelected(index) },
            )
        }
    }
    if (onSubtitleOffsetChange != null && subtitlesEnabled) {
        Spacer(modifier = Modifier.height(SubtitleStyleRowSpacing))
        SubtitleTimingCard(offsetMs = subtitleOffsetMs, onOffsetChange = onSubtitleOffsetChange)
    }
    Spacer(modifier = Modifier.height(SubtitleStyleRowSpacing))
    val navRows = if (onAddSubtitleFile != null) 2 else 1
    FlowRowGroup {
        if (onAddSubtitleFile != null) {
            FlowNavRow(
                title = stringResource(R.string.subtitle_add_file),
                leadingIcon = Icons.Filled.FileOpen,
                shape = flowRowGroupShape(0, navRows),
                onClick = onAddSubtitleFile,
            )
        }
        FlowNavRow(
            title = stringResource(R.string.subtitle_style),
            leadingIcon = Icons.Filled.Tune,
            shape = flowRowGroupShape(navRows - 1, navRows),
            onClick = onShowStyleCustomizer,
        )
    }
}

/** The track's name, with what kind of track it is when that is not a plain authored one. */
@Composable
private fun subtitleRowTitle(
    subtitle: SubtitleOption,
    index: Int,
): String {
    val name = subtitle.label.ifBlank { stringResource(R.string.subtitle_track_number, index + 1) }
    val kind =
        when {
            subtitle.isTranslated -> stringResource(R.string.subtitle_translated)
            subtitle.isLabelFromSource -> return name
            subtitle.isAutoGenerated -> stringResource(R.string.quality_auto)
            subtitle.isForced -> stringResource(R.string.subtitle_forced)
            else -> return name
        }
    return stringResource(R.string.subtitle_auto_generated_template, name, kind)
}

private val SubtitleStyleRowSpacing = 12.dp

@Composable
internal fun audioTrackDisplayLabel(
    track: AudioTrackOption?,
    fallbackIndex: Int,
): String =
    track?.label?.takeIf { it.isNotBlank() }
        ?: track?.language?.takeIf { it.isNotBlank() }
        ?: audioTrackFallbackLabel(fallbackIndex)
