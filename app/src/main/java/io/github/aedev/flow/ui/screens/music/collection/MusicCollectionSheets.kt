package io.github.aedev.flow.ui.screens.music.collection

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.github.aedev.flow.ui.components.shared.AccountPlaylistOptions
import io.github.aedev.flow.ui.components.shared.CollectionCoverLabels
import io.github.aedev.flow.ui.components.shared.CollectionCoverSheet
import io.github.aedev.flow.ui.components.shared.CollectionEditDialog
import io.github.aedev.flow.ui.components.shared.CollectionTarget
import io.github.aedev.flow.ui.components.shared.CoverCandidate
import io.github.aedev.flow.ui.components.shared.DeleteCollectionDialog
import io.github.aedev.flow.ui.components.shared.MergeIntoCollectionSheet
import io.github.aedev.flow.utils.ThumbnailUrlResolver

private const val CANDIDATE_PX = 300

/** The sheet or dialog a music page has open. */
internal sealed interface CollectionSheet {
    data object AddSongs : CollectionSheet

    data object Edit : CollectionSheet

    data object Delete : CollectionSheet

    data object Cover : CollectionSheet

    /** [songs] null means every song on the page. */
    data class AddTo(
        val songs: List<MusicTrack>?,
    ) : CollectionSheet
}

@Composable
internal fun CollectionSheets(
    sheet: CollectionSheet?,
    details: PlaylistDetails,
    viewModel: MusicCollectionViewModel,
    onPreview: (MusicTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    when (sheet) {
        CollectionSheet.AddSongs -> {
            val search by viewModel.songSearch.state.collectAsStateWithLifecycle()
            MusicAddSongsSheet(
                search = search,
                inPlaylist = remember(details.tracks) { details.tracks.mapTo(HashSet()) { it.videoId } },
                onQueryChange = viewModel.songSearch::search,
                onAdd = viewModel::addTrack,
                onPreview = onPreview,
                onDismiss = {
                    onDismiss()
                    viewModel.songSearch.clear()
                },
            )
        }

        is CollectionSheet.AddTo -> {
            val targets by viewModel.mergeTargets.collectAsStateWithLifecycle()
            var creating by remember { mutableStateOf(false) }
            MergeIntoCollectionSheet(
                targets =
                    remember(targets) {
                        targets.map {
                            CollectionTarget(
                                id = it.id,
                                name = it.name,
                                thumbnailUrl = it.thumbnailUrl,
                                itemCount = it.videoCount,
                            )
                        }
                    },
                placeholder = Icons.Rounded.MusicNote,
                itemCountLabel = { pluralStringResource(R.plurals.songs_count_template, it, it) },
                createLabel = stringResource(R.string.create_new_playlist),
                onSelect = { target -> targets.firstOrNull { it.id == target.id }?.let { viewModel.addTo(it, sheet.songs) } },
                onCreateNew = { creating = true },
                onDismiss = onDismiss,
            )
            if (creating) {
                CollectionEditDialog(
                    title = stringResource(R.string.create_new_playlist),
                    confirmLabel = stringResource(R.string.create),
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    onDismiss = { creating = false },
                    onConfirm = { name, description ->
                        viewModel.createAndAdd(name, description, sheet.songs)
                        onDismiss()
                    },
                )
            }
        }

        CollectionSheet.Edit -> {
            val state by viewModel.state.collectAsStateWithLifecycle()
            var privacy by remember { mutableStateOf(state.accountPrivacy) }
            CollectionEditDialog(
                title = stringResource(R.string.edit_playlist_action),
                confirmLabel = stringResource(R.string.action_save),
                initialName = details.title,
                initialDescription = details.description.orEmpty(),
                icon = Icons.Rounded.Edit,
                extra =
                    privacy?.let { shown ->
                        {
                            AccountPlaylistOptions(
                                viewModel.collectionId.removePrefix("VL"),
                                state.accountPrivacy,
                                shown,
                                onSelect = { privacy = it },
                            )
                        }
                    },
                onDismiss = onDismiss,
                onConfirm = { name, description ->
                    viewModel.updateDetails(name, description, privacy)
                    onDismiss()
                },
            )
        }

        CollectionSheet.Cover -> {
            val state by viewModel.state.collectAsStateWithLifecycle()
            CollectionCoverSheet(
                automaticCover = state.automaticCover.takeIf { it.isNotBlank() },
                hasCustomCover = state.customCover != null,
                candidates =
                    remember(details.tracks) {
                        details.tracks.distinctBy { it.videoId }.map {
                            CoverCandidate(
                                it.videoId,
                                it.title,
                                ThumbnailUrlResolver.resolveMusicThumbnail(it.videoId, it.thumbnailUrl, CANDIDATE_PX),
                            )
                        }
                    },
                labels =
                    CollectionCoverLabels(
                        automaticSupporting = stringResource(R.string.playlist_cover_first_song),
                        fromEntries = stringResource(R.string.playlist_cover_from_song),
                        entriesIcon = Icons.Rounded.LibraryMusic,
                    ),
                placeholder = Icons.Rounded.MusicNote,
                onAutomatic = { viewModel.setCover(null) },
                onCandidate = { viewModel.setCover(it.id) },
                onImage = viewModel::setCoverImage,
                onDismiss = onDismiss,
            )
        }

        CollectionSheet.Delete -> {
            DeleteCollectionDialog(
                collectionName = details.title,
                onDismiss = onDismiss,
                onConfirm = {
                    onDismiss()
                    viewModel.delete()
                },
            )
        }

        null -> {
            Unit
        }
    }
}
