package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.video.DownloadStreamPolicy
import io.github.aedev.flow.innertube.models.response.PlayerResponse.StreamingData.Format
import io.github.aedev.flow.player.stream.StreamSizeEstimator

internal val DownloadRowGap = 10.dp

/** The sound a video downloads with: its language when it has dubs, and the quality when there is a choice of it. */
@Composable
internal fun DownloadAudioRows(
    streams: List<Format>,
    selected: Format?,
    onSelect: (Format) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracks = remember(streams) { DownloadStreamPolicy.audioTrackChoices(streams) }
    val qualities = remember(streams, selected) { DownloadStreamPolicy.audioQualityChoices(streams, selected) }
    Column(verticalArrangement = Arrangement.spacedBy(DownloadRowGap), modifier = modifier) {
        if (tracks.size > 1) {
            DownloadAudioTrackRow(
                tracks = tracks,
                selected = selected,
                onSelect = { onSelect(DownloadStreamPolicy.sameQualityIn(streams, track = it, current = selected)) },
            )
        }
        if (qualities.size > 1) {
            DownloadDropdownRow(
                label = stringResource(R.string.download_audio_quality),
                value = selected?.let { bitrateLabel(it) }.orEmpty(),
                options = qualities.map { quality -> bitrateLabel(quality) to { onSelect(quality) } },
            )
        }
    }
}

/** Whether [DownloadAudioRows] has anything to ask about [streams]. */
internal fun hasAudioChoice(
    streams: List<Format>,
    selected: Format?,
): Boolean =
    DownloadStreamPolicy.audioTrackChoices(streams).size > 1 || DownloadStreamPolicy.audioQualityChoices(streams, selected).size > 1

/** What each resolution takes with [audio] beside it; [streamSizes] counts the best audio the video has. */
@Composable
internal fun rememberDownloadSizes(
    streamSizes: Map<String, Long>,
    videoFormats: List<Format>,
    audio: Format?,
    durationSeconds: Int,
): Map<String, Long> =
    remember(streamSizes, videoFormats, audio, durationSeconds) {
        if (audio == null || streamSizes.isEmpty()) {
            streamSizes
        } else {
            StreamSizeEstimator.fromInnerTubeFormats(videoFormats, listOf(audio), durationSeconds * MS_PER_SECOND).ifEmpty { streamSizes }
        }
    }

@Composable
private fun bitrateLabel(format: Format): String = "${DownloadStreamPolicy.audioBitrateKbps(format)} ${stringResource(R.string.kbps)}"

/** The language the video downloads with: the original or one of its dubs. */
@Composable
private fun DownloadAudioTrackRow(
    tracks: List<Format>,
    selected: Format?,
    onSelect: (Format) -> Unit,
) {
    DownloadDropdownRow(
        label = stringResource(R.string.audio_track),
        value = selected?.let { audioTrackLabel(it) }.orEmpty(),
        options = tracks.map { track -> audioTrackLabel(track) to { onSelect(track) } },
    )
}

/** YouTube already names the original track "… original"; a track named only by its locale gets the word added. */
@Composable
private fun audioTrackLabel(track: Format): String {
    val original = stringResource(R.string.audio_track_original)
    val language = DownloadStreamPolicy.audioLanguageLabel(track) ?: return original
    return if (track.isOriginal && !language.contains(original, ignoreCase = true)) {
        listOf(language, original).joinToString(stringResource(R.string.list_separator_dot))
    } else {
        language
    }
}

private const val MS_PER_SECOND = 1_000L
