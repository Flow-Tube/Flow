package io.github.aedev.flow.ui.components.shared

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video

@Composable
fun SaveVideoSheet(
    video: Video,
    onDismiss: () -> Unit,
    viewModel: SaveVideoViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val watchLaterVideos by viewModel.watchLaterVideos.collectAsStateWithLifecycle()
    val savedIds by viewModel.savedIds.collectAsStateWithLifecycle()
    val accountChoices by viewModel.accountChoices.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(video.id) { viewModel.loadMembership(video.id) }

    val watchLaterEntry =
        CollectionSheetEntry(
            id = PlaylistRepository.WATCH_LATER_ID,
            name = stringResource(R.string.watch_later),
            supporting =
                pluralStringResource(
                    R.plurals.videos_count_template,
                    watchLaterVideos.size,
                    watchLaterVideos.size,
                ),
            thumbnailUrl = watchLaterVideos.firstOrNull()?.thumbnailUrl.orEmpty(),
            isSaved = PlaylistRepository.WATCH_LATER_ID in savedIds,
        )
    val entries =
        listOf(watchLaterEntry) +
            playlists.map { playlist ->
                CollectionSheetEntry(
                    id = playlist.id,
                    name = playlist.name,
                    supporting =
                        pluralStringResource(
                            R.plurals.videos_count_template,
                            playlist.videoCount,
                            playlist.videoCount,
                        ),
                    thumbnailUrl = playlist.thumbnailUrl,
                    isSaved = playlist.id in savedIds,
                )
            }

    SaveToCollectionSheet(
        title = stringResource(R.string.save_to),
        entries = entries,
        placeholderIcon = Icons.AutoMirrored.Outlined.PlaylistPlay,
        createLabel = stringResource(R.string.create_new_playlist),
        emptyLabel = stringResource(R.string.no_playlists_found),
        onToggle = { entry -> viewModel.toggle(video, entry.id) },
        onCreateNew = { showCreateDialog = true },
        onDismiss = onDismiss,
        group = accountChoices?.let { choices -> viewModel.account?.let { accountGroup(it, choices) } },
        onGroupToggle = { entry -> viewModel.toggleOnAccount(video.id, entry.id) },
    )

    if (showCreateDialog) {
        CollectionEditDialog(
            title = stringResource(R.string.create_new_playlist),
            confirmLabel = stringResource(R.string.create),
            icon = Icons.Default.PlaylistAdd,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description ->
                viewModel.createAndAdd(video, name, description)
                showCreateDialog = false
            },
        )
    }
}

@Composable
private fun accountGroup(
    account: AccountPlaylists,
    state: SaveVideoViewModel.AccountChoices,
): CollectionSheetGroup =
    CollectionSheetGroup(
        title = stringResource(account.groupLabel),
        entries =
            state.choices.map { choice ->
                CollectionSheetEntry(
                    id = choice.id,
                    name = choice.title,
                    supporting = choice.privacy?.let { stringResource(account.privacyLabel(it)) }.orEmpty(),
                    thumbnailUrl = "",
                    isSaved = choice.containsVideo,
                )
            },
        isLoading = state.isLoading,
        message = if (state.failed) stringResource(account.failedLabel) else null,
    )
