package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.VideoQuality
import io.github.aedev.flow.data.video.DownloadBatchQuality
import io.github.aedev.flow.player.stream.VideoCodecUtils
import io.github.aedev.flow.ui.components.shared.DownloadChoiceTile
import io.github.aedev.flow.ui.components.shared.DownloadSheetButton
import io.github.aedev.flow.ui.components.shared.DownloadSheetFrame
import io.github.aedev.flow.ui.components.shared.DownloadSheetPadding
import io.github.aedev.flow.ui.components.shared.DownloadTileGrid
import io.github.aedev.flow.ui.components.shared.FlowSectionHeader
import io.github.aedev.flow.ui.components.shared.resolutionBadge

private val VideoChoices =
    listOf(
        DownloadBatchQuality.SAME_AS_DOWNLOADS,
        DownloadBatchQuality.BEST,
        DownloadBatchQuality.Q_1080P,
        DownloadBatchQuality.Q_720P,
        DownloadBatchQuality.Q_480P,
    )
private val AudioChoices = listOf(DownloadBatchQuality.AUDIO_ONLY)
private const val COLUMNS = 3

/** Asks what the picked videos of a playlist download as: a video quality, or audio only. */
@Composable
internal fun PlaylistDownloadSheet(
    choice: PlaylistDownloadChoice,
    onDownload: (DownloadBatchQuality) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember(choice) {
        mutableStateOf(choice.initial.takeIf { it in VideoChoices || it in AudioChoices } ?: DownloadBatchQuality.SAME_AS_DOWNLOADS)
    }
    val yourQuality =
        if (choice.yourQuality == VideoQuality.AUTO) stringResource(R.string.quality_auto) else choice.yourQuality.label

    DownloadSheetFrame(
        title = pluralStringResource(R.plurals.playlist_download_sheet_title, choice.count, choice.count),
        slot = null,
        onDismiss = onDismiss,
        footer = { sheet ->
            DownloadSheetButton(
                label = stringResource(R.string.download),
                enabled = true,
                onClick = { sheet.hideThen { onDownload(selected) } },
            )
        },
    ) {
        FlowSectionHeader(text = stringResource(R.string.video))
        DownloadTileGrid(items = VideoChoices, columns = COLUMNS) { quality, modifier ->
            DownloadChoiceTile(
                title = videoChoiceTitle(quality),
                detail = yourQuality.takeIf { quality == DownloadBatchQuality.SAME_AS_DOWNLOADS },
                badge = quality.targetHeight?.let(::resolutionBadge)?.let { stringResource(it) },
                checked = quality == selected,
                onClick = { selected = quality },
                modifier = modifier,
            )
        }
        FlowSectionHeader(text = stringResource(R.string.download_audio))
        DownloadTileGrid(items = AudioChoices, columns = COLUMNS) { quality, modifier ->
            DownloadChoiceTile(
                title = stringResource(R.string.ui_audio_only),
                detail = null,
                badge = null,
                checked = quality == selected,
                onClick = { selected = quality },
                modifier = modifier,
            )
        }
        if (choice.alreadyDownloaded > 0) {
            Text(
                text =
                    pluralStringResource(
                        R.plurals.playlist_download_already_downloaded,
                        choice.alreadyDownloaded,
                        choice.alreadyDownloaded,
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = DownloadSheetPadding, end = DownloadSheetPadding, top = DownloadSheetPadding),
            )
        }
    }
}

@Composable
private fun videoChoiceTitle(quality: DownloadBatchQuality): String =
    when (val height = quality.targetHeight) {
        null -> stringResource(R.string.download_batch_your_quality)
        0 -> stringResource(R.string.download_quality_best)
        else -> VideoCodecUtils.qualityLabelWithFrameRate(height, 0)
    }
