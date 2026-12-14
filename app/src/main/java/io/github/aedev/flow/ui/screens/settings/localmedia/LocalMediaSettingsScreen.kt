package io.github.aedev.flow.ui.screens.settings.localmedia

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.localmedia.LocalMediaSettings
import io.github.aedev.flow.ui.components.settings.SettingsPage
import io.github.aedev.flow.ui.components.settings.choice
import io.github.aedev.flow.ui.components.settings.info
import io.github.aedev.flow.ui.components.settings.switch
import io.github.aedev.flow.ui.components.shared.FlowChoice
import io.github.aedev.flow.ui.components.shared.FlowChoiceDialog
import io.github.aedev.flow.ui.components.shared.FlowNavRow
import io.github.aedev.flow.ui.components.shared.FlowSwitchRow
import io.github.aedev.flow.ui.screens.settings.index.LocalMediaIndex

/** What Local media reads and leaves out: videos or music, folders, single files, voice notes and short audio. */
@Composable
internal fun LocalMediaSettingsScreen(
    onBack: (() -> Unit)?,
    highlight: String?,
    viewModel: LocalMediaSettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var pickingMinimum by rememberSaveable { mutableStateOf(false) }
    val noFolders = stringResource(R.string.local_setting_no_folders)
    val noHiddenFiles = stringResource(R.string.local_setting_no_hidden_files)

    SettingsPage(
        title = stringResource(R.string.settings_local_media_title),
        onBack = onBack,
        highlight = highlight,
    ) {
        group(key = "local_media.kinds", header = R.string.local_section_library) {
            // The last kind left on can't go off: a library of neither would only be empty.
            switch(
                LocalMediaIndex.showVideos,
                settings.readsVideos,
                viewModel::setShowVideos,
                enabled = !settings.readsVideos || settings.readsMusic,
                icon = Icons.Outlined.VideoLibrary,
            )
            switch(
                LocalMediaIndex.showMusic,
                settings.readsMusic,
                viewModel::setShowMusic,
                enabled = !settings.readsMusic || settings.readsVideos,
                icon = Icons.Outlined.LibraryMusic,
            )
            switch(
                LocalMediaIndex.continueWatching,
                settings.showContinueWatching,
                viewModel::setShowContinueWatching,
                enabled = settings.readsVideos,
                icon = Icons.Outlined.History,
            )
        }
        group(key = "local_media.rules", header = R.string.settings_local_media_title) {
            switch(
                LocalMediaIndex.hideAppAudio,
                settings.hideAppAudio,
                viewModel::setHideAppAudio,
                enabled = settings.readsMusic,
                icon = Icons.Outlined.MicOff,
            )
            choice(
                LocalMediaIndex.minAudio,
                onClick = { pickingMinimum = true },
                enabled = settings.readsMusic,
                icon = Icons.Outlined.Timer,
            ) {
                minimumLabel(settings.minAudioSeconds)
            }
        }
        group(key = "local_media.folders", header = R.string.local_setting_folders, footer = R.string.local_setting_folders_desc) {
            if (entries.folders.isEmpty()) {
                info(LocalMediaIndex.folders, value = noFolders)
            } else {
                entries.folders.forEachIndexed { index, folder ->
                    val key = if (index == 0) LocalMediaIndex.folders.key else "local_media.folder.${folder.id}"
                    row(key) { shape -> LocalFolderRow(folder, shape, onShownChange = { viewModel.setFolderShown(folder, it) }) }
                }
            }
        }
        group(key = "local_media.files", header = R.string.local_setting_hidden_files) {
            if (entries.hiddenFiles.isEmpty()) {
                info(LocalMediaIndex.hiddenFiles, value = noHiddenFiles)
            } else {
                entries.hiddenFiles.forEachIndexed { index, item ->
                    val key = if (index == 0) LocalMediaIndex.hiddenFiles.key else "local_media.file.${item.mediaId}"
                    row(key) { shape ->
                        FlowNavRow(
                            title = item.title,
                            supportingText = item.folderName.ifBlank { null },
                            onClick = { viewModel.showFile(item) },
                            leadingIcon = Icons.Outlined.VisibilityOff,
                            shape = shape,
                            trailingContent = {
                                TextButton(onClick = { viewModel.showFile(item) }) {
                                    Text(stringResource(R.string.local_setting_show_folder))
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (pickingMinimum) {
        FlowChoiceDialog(
            title = stringResource(R.string.local_setting_min_audio),
            options = LocalMediaSettings.MIN_AUDIO_CHOICES.map { FlowChoice(it, minimumLabel(it)) },
            selected = settings.minAudioSeconds,
            onSelect = viewModel::setMinAudioSeconds,
            onDismiss = { pickingMinimum = false },
        )
    }
}

/** A folder's switch, or for a hidden folder the device no longer has, a row that forgets it. */
@Composable
private fun LocalFolderRow(
    folder: LocalFolderSetting,
    shape: Shape,
    onShownChange: (Boolean) -> Unit,
) {
    val name = folder.name ?: stringResource(R.string.local_setting_folder_unknown)
    if (!folder.onDevice) {
        FlowNavRow(
            title = name,
            supportingText = stringResource(R.string.local_setting_folder_missing),
            onClick = { onShownChange(true) },
            leadingIcon = Icons.Outlined.FolderOff,
            shape = shape,
            trailingContent = {
                TextButton(onClick = { onShownChange(true) }) { Text(stringResource(R.string.local_setting_remove_folder)) }
            },
        )
    } else {
        FlowSwitchRow(
            title = name,
            supportingText = folder.fileCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.local_setting_folder_files, it, it) },
            checked = folder.shown,
            onCheckedChange = onShownChange,
            leadingIcon = if (folder.shown) Icons.Outlined.Folder else Icons.Outlined.FolderOff,
            shape = shape,
        )
    }
}

@Composable
private fun minimumLabel(seconds: Int): String =
    if (seconds <= 0) {
        stringResource(R.string.local_setting_min_audio_off)
    } else {
        pluralStringResource(R.plurals.local_setting_seconds, seconds, seconds)
    }
