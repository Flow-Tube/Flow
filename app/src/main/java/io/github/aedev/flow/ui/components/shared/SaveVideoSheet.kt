package io.github.aedev.flow.ui.components.shared

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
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
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video

@Composable
fun SaveVideoSheet(
    video: Video,
    onDismiss: () -> Unit,
    viewModel: SaveVideoViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
    val savedIds by viewModel.savedIds.collectAsStateWithLifecycle()
    val accountChoices by viewModel.account.choices.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(video.id) { viewModel.loadMembership(video.id) }

    val inWatchLater = remember(savedIds, accountChoices) { viewModel.isInWatchLater(savedIds) }
    val accountEntries = accountSaveEntries(viewModel.account, accountChoices)
    val accountIds = remember(accountEntries) { accountEntries.mapTo(HashSet(), CollectionSheetEntry::id) }
    val own = playlists.filterNot { it.id in accountIds }
    val entries = videoCollectionEntries(own, watchLater, savedIds, inWatchLater) + accountEntries

    SaveToCollectionSheet(
        title = stringResource(R.string.save_to),
        entries = entries,
        placeholderIcon = Icons.AutoMirrored.Outlined.PlaylistPlay,
        createLabel = stringResource(R.string.create_new_playlist),
        emptyLabel = stringResource(R.string.no_playlists_found),
        onToggle = { entry -> viewModel.toggle(video, entry.id) },
        onCreateNew = { showCreateDialog = true },
        onDismiss = onDismiss,
    )

    if (showCreateDialog) {
        CollectionEditDialog(
            title = stringResource(R.string.create_new_playlist),
            confirmLabel = stringResource(R.string.create),
            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description ->
                viewModel.createAndAdd(video, name, description)
                showCreateDialog = false
            },
        )
    }
}

/**
 * Adds several videos to a playlist at once. Each list picked gets them all, once; a list that
 * already had some keeps those where they were. [suggestedName] fills in a new playlist's name.
 */
@Composable
fun SaveVideosSheet(
    videos: List<Video>,
    onDismiss: () -> Unit,
    suggestedName: String = "",
    viewModel: SaveVideoViewModel = hiltViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
    val filledIds by viewModel.filledIds.collectAsStateWithLifecycle()
    val accountChoices by viewModel.account.choices.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(videos) { viewModel.startSavingSeveral(videos) }

    val accountEntries = accountSaveEntries(viewModel.account, accountChoices)
    val accountIds = remember(accountEntries) { accountEntries.mapTo(HashSet(), CollectionSheetEntry::id) }
    val own = playlists.filterNot { it.id in accountIds }

    SaveToCollectionSheet(
        title = pluralStringResource(R.plurals.save_videos_to_title, videos.size, videos.size),
        entries = videoCollectionEntries(own, watchLater, filledIds, PlaylistRepository.WATCH_LATER_ID in filledIds) + accountEntries,
        placeholderIcon = Icons.AutoMirrored.Outlined.PlaylistPlay,
        createLabel = stringResource(R.string.create_new_playlist),
        emptyLabel = stringResource(R.string.no_playlists_found),
        onToggle = { entry -> viewModel.addAll(videos, entry.id) },
        onCreateNew = { showCreateDialog = true },
        onDismiss = onDismiss,
    )

    if (showCreateDialog) {
        CollectionEditDialog(
            title = stringResource(R.string.create_new_playlist),
            confirmLabel = stringResource(R.string.create),
            icon = Icons.AutoMirrored.Filled.PlaylistAdd,
            initialName = suggestedName,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description ->
                viewModel.createAndAddAll(videos, name, description)
                showCreateDialog = false
            },
        )
    }
}

@Composable
private fun videoCollectionEntries(
    playlists: List<PlaylistInfo>,
    watchLater: WatchLaterSummary,
    savedIds: Set<String>,
    inWatchLater: Boolean,
): List<CollectionSheetEntry> {
    val watchLaterEntry =
        CollectionSheetEntry(
            id = PlaylistRepository.WATCH_LATER_ID,
            name = stringResource(R.string.watch_later),
            supporting = pluralStringResource(R.plurals.videos_count_template, watchLater.count, watchLater.count),
            thumbnailUrl = watchLater.thumbnailUrl,
            isSaved = inWatchLater,
        )
    return listOf(watchLaterEntry) +
        playlists.map { playlist ->
            CollectionSheetEntry(
                id = playlist.id,
                name = playlist.name,
                supporting = pluralStringResource(R.plurals.videos_count_template, playlist.videoCount, playlist.videoCount),
                thumbnailUrl = playlist.thumbnailUrl,
                isSaved = playlist.id in savedIds,
            )
        }
}
