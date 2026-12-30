package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.ui.components.library.PlaylistCreationTarget
import io.github.aedev.flow.ui.components.shared.CollectionEditDialog
import io.github.aedev.flow.ui.components.shared.DeleteCollectionDialog
import io.github.aedev.flow.ui.components.shared.PlaylistPrivacyPicker
import io.github.aedev.flow.ui.screens.music.MusicPlaylistsViewModel

/** Names a new playlist and makes it on the signed-in account, or in Flow. */
@Composable
internal fun PlaylistCreateDialog(
    target: PlaylistCreationTarget,
    viewModel: PlaylistsViewModel,
    musicViewModel: MusicPlaylistsViewModel,
    onDismiss: () -> Unit,
) {
    val isVideo = target == PlaylistCreationTarget.Video
    val onAccount by viewModel.createsOnAccount.collectAsStateWithLifecycle()
    var privacy by remember { mutableStateOf(PlaylistPrivacy.PRIVATE) }
    CollectionEditDialog(
        title =
            stringResource(
                if (isVideo) R.string.create_new_playlist else R.string.new_playlist_button,
            ),
        confirmLabel = stringResource(R.string.create),
        icon = if (isVideo) Icons.Default.VideoLibrary else Icons.Default.MusicNote,
        extra = if (onAccount) ({ PlaylistPrivacyPicker(privacy, onSelect = { privacy = it }) }) else null,
        onDismiss = onDismiss,
        onConfirm = { name, description ->
            viewModel.createOnAccount(name, description, music = !isVideo, privacy = privacy) {
                if (isVideo) {
                    viewModel.createPlaylist(name, description)
                } else {
                    musicViewModel.createPlaylist(name, description)
                }
            }
            onDismiss()
        },
    )
}

/** Asks before a playlist is deleted, or for a music one's new name, and changes it where it lives: on the account or in Flow. */
@Composable
internal fun PlaylistsChangeDialogs(
    videoToDelete: PlaylistInfo?,
    musicToDelete: PlaylistInfo?,
    musicToRename: PlaylistInfo?,
    accountIds: Set<String>,
    accountOwnIds: Set<String>,
    viewModel: PlaylistsViewModel,
    musicViewModel: MusicPlaylistsViewModel,
    onDismiss: () -> Unit,
) {
    (videoToDelete ?: musicToDelete)?.let { playlist ->
        DeleteCollectionDialog(
            collectionName = playlist.name,
            onDismiss = onDismiss,
            onConfirm = {
                when {
                    playlist.id in accountIds -> viewModel.removeFromAccount(playlist.id, playlist.id in accountOwnIds)
                    videoToDelete != null -> viewModel.deletePlaylist(playlist.id)
                    else -> musicViewModel.deletePlaylist(playlist.id)
                }
                onDismiss()
            },
        )
    }

    musicToRename?.let { playlist ->
        CollectionEditDialog(
            title = stringResource(R.string.rename_playlist_title),
            confirmLabel = stringResource(R.string.action_rename),
            initialName = playlist.name,
            showDescription = false,
            onDismiss = onDismiss,
            onConfirm = { name, _ ->
                if (playlist.id in accountOwnIds) {
                    viewModel.renameOnAccount(playlist.id, name)
                } else {
                    musicViewModel.renamePlaylist(playlist.id, name)
                }
                onDismiss()
            },
        )
    }
}
