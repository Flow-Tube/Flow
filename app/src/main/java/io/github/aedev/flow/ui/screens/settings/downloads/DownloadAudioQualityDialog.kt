package io.github.aedev.flow.ui.screens.settings.downloads

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.aedev.flow.data.local.MusicAudioQuality
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowChoiceDialog
import io.github.aedev.flow.ui.screens.settings.quality.MusicQualities
import io.github.aedev.flow.ui.screens.settings.quality.musicQualityLabel

/** The sound a download takes. Auto is left out: a file keeps its quality whatever the network was. */
@Composable
internal fun DownloadAudioQualityDialog(
    @StringRes title: Int,
    selected: MusicAudioQuality,
    onSelect: (MusicAudioQuality) -> Unit,
    onDismiss: () -> Unit,
) {
    FlowChoiceDialog(
        title = stringResource(title),
        options = MusicQualities.filter { it != MusicAudioQuality.AUTO }.map { FlowChoice(it, stringResource(musicQualityLabel(it))) },
        selected = selected,
        onSelect = onSelect,
        onDismiss = onDismiss,
    )
}
