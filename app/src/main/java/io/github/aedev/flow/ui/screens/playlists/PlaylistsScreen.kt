package io.github.aedev.flow.ui.screens.playlists

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.account.withAccountItems
import io.github.aedev.flow.data.backup.ExportKind
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.playlist.PlaylistImport
import io.github.aedev.flow.data.playlist.PlaylistListOrder
import io.github.aedev.flow.ui.components.layout.LocalFlowBottomInsets
import io.github.aedev.flow.ui.components.layout.floatAboveBottomChrome
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.library.PlaylistCreationFabMenu
import io.github.aedev.flow.ui.components.library.PlaylistCreationTarget
import io.github.aedev.flow.ui.components.library.PlaylistLibraryFilterRow
import io.github.aedev.flow.ui.components.library.PlaylistOwnershipFilter
import io.github.aedev.flow.ui.components.library.message
import io.github.aedev.flow.ui.components.shared.CollectionEditDialog
import io.github.aedev.flow.ui.components.shared.DeleteCollectionDialog
import io.github.aedev.flow.ui.components.shared.MediaKind
import io.github.aedev.flow.ui.components.shared.PlaylistPrivacyPicker
import io.github.aedev.flow.ui.components.shared.quickactions.sharedQuickActionsViewModel
import io.github.aedev.flow.ui.screens.music.MusicPlaylistsViewModel
import io.github.aedev.flow.utils.PLAYLIST_FILE_MIME_TYPE
import kotlinx.coroutines.launch

private val FabMenuPadding = 16.dp

// Some file pickers label a .json file as plain text or a generic binary.
private val PlaylistFileTypes = arrayOf(PLAYLIST_FILE_MIME_TYPE, ExportKind.PLAYLISTS.mimeType, "text/plain", "application/octet-stream")

/** [fixedKind] opens the page on one kind only, for a Library that lists the two separately. */
@Composable
fun PlaylistsScreen(
    onBackClick: () -> Unit,
    onVideoPlaylistClick: (PlaylistInfo) -> Unit,
    onMusicPlaylistClick: (PlaylistInfo) -> Unit,
    modifier: Modifier = Modifier,
    onPlayPlaylist: ((PlaylistInfo) -> Unit)? = null,
    fixedKind: MediaKind? = null,
    viewModel: PlaylistsViewModel = hiltViewModel(),
    musicViewModel: MusicPlaylistsViewModel = hiltViewModel(),
) {
    val videoState by viewModel.uiState.collectAsStateWithLifecycle()
    val musicState by musicViewModel.uiState.collectAsStateWithLifecycle()
    val listOrder by viewModel.listOrder.collectAsStateWithLifecycle()
    val videoCompact by viewModel.videoCompactLayout.collectAsStateWithLifecycle()
    val musicCompact by viewModel.musicCompactLayout.collectAsStateWithLifecycle()
    val compactCards by viewModel.compactCards.collectAsStateWithLifecycle()
    val cardColour by viewModel.cardColour.collectAsStateWithLifecycle()
    val rememberedShowMusic by viewModel.showMusic.collectAsStateWithLifecycle()
    val contentKind: MediaKind? =
        fixedKind ?: rememberedShowMusic?.let { showMusic -> if (showMusic) MediaKind.Music else MediaKind.Videos }
    val compact = if (contentKind == MediaKind.Music) musicCompact else videoCompact
    var ownershipFilter by rememberSaveable { mutableStateOf(PlaylistOwnershipFilter.All) }
    var reordering by rememberSaveable { mutableStateOf(false) }
    var selection by rememberSaveable(stateSaver = PlaylistSelection.Saver) { mutableStateOf(PlaylistSelection()) }
    var merging by rememberSaveable { mutableStateOf(false) }
    var creationTarget by remember { mutableStateOf<PlaylistCreationTarget?>(null) }
    var videoToDelete by remember { mutableStateOf<PlaylistInfo?>(null) }
    var musicToRename by remember { mutableStateOf<PlaylistInfo?>(null) }
    var musicToDelete by remember { mutableStateOf<PlaylistInfo?>(null) }

    val ownedPlaylists = if (contentKind == MediaKind.Music) musicState.playlists else videoState.playlists
    val savedPlaylists = if (contentKind == MediaKind.Music) musicState.savedPlaylists else videoState.savedPlaylists
    val accountVideoPlaylists by viewModel.accountVideoPlaylists.collectAsStateWithLifecycle()
    val accountMusicPlaylists by viewModel.accountMusicPlaylists.collectAsStateWithLifecycle()
    val accountPlaylists = if (contentKind == MediaKind.Music) accountMusicPlaylists else accountVideoPlaylists
    val accountIds = remember(accountPlaylists) { accountPlaylists.mapTo(HashSet()) { it.playlist.id } }
    val accountOwnIds = remember(accountPlaylists) { accountPlaylists.filter { it.isOwn }.mapTo(HashSet()) { it.playlist.id } }
    val movableIds =
        remember(ownedPlaylists, accountIds) {
            if (accountIds.isEmpty()) {
                emptySet()
            } else {
                ownedPlaylists.mapNotNullTo(HashSet()) {
                    it.id.takeIf { id ->
                        id !in accountIds &&
                            id != PlaylistRepository.WATCH_LATER_ID &&
                            id != PlaylistRepository.SAVED_SHORTS_ID
                    }
                }
            }
        }
    val visiblePlaylists =
        remember(ownedPlaylists, savedPlaylists, accountPlaylists, ownershipFilter, listOrder) {
            val (own, saved) = accountPlaylists.partition { it.isOwn }
            orderedPlaylists(
                ownedPlaylists.withAccountItems(own.map { it.playlist }, PlaylistInfo::id),
                savedPlaylists.withAccountItems(saved.map { it.playlist }, PlaylistInfo::id),
                ownershipFilter,
                listOrder,
            )
        }
    val ownedMusicPlaylistIds =
        remember(musicState.playlists) {
            musicState.playlists.mapTo(HashSet(), PlaylistInfo::id)
        }
    val isLoading =
        when (contentKind) {
            MediaKind.Videos -> videoState.isLoading
            MediaKind.Music -> musicState.isLoading
            null -> true
        }
    val isReordering = reordering && listOrder == PlaylistListOrder.CUSTOM

    val selectedPlaylists = selection.among(visiblePlaylists)

    fun selectKind(kind: MediaKind) {
        selection = PlaylistSelection()
        viewModel.setShowMusic(kind == MediaKind.Music)
    }

    val context = LocalContext.current
    val quickActions = sharedQuickActionsViewModel()
    val scope = rememberCoroutineScope()
    val importLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isEmpty()) return@rememberLauncherForActivityResult
            scope.launch {
                val result = viewModel.importPlaylists(uris, context.getString(R.string.imported_playlist_default_name))
                quickActions.announce(result.message(context))
                if (result is PlaylistImport.Imported) {
                    val info =
                        PlaylistInfo(
                            id = result.playlistId,
                            name = result.name,
                            description = "",
                            videoCount = result.videoCount,
                            thumbnailUrl = "",
                            isPrivate = true,
                            createdAt = System.currentTimeMillis(),
                        )
                    if (fixedKind == null) selectKind(if (result.isMusic) MediaKind.Music else MediaKind.Videos)
                    if (result.isMusic) onMusicPlaylistClick(info) else onVideoPlaylistClick(info)
                }
            }
        }
    val exportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportKind.PLAYLISTS.mimeType)) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val count = viewModel.exportAll(uri)
                quickActions.announce(
                    if (count == null) {
                        context.getString(R.string.playlists_export_failed)
                    } else {
                        context.resources.getQuantityString(R.plurals.playlists_exported, count, count)
                    },
                )
            }
        }

    LaunchedEffect(contentKind) {
        if (contentKind == MediaKind.Music) {
            musicViewModel.enrichMusicPlaylistStubs()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message -> quickActions.announce(message.resolve(context), message.undo) }
    }

    BackHandler(enabled = isReordering) { reordering = false }
    BackHandler(enabled = selection.active) { selection = PlaylistSelection() }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            FlowTopBar(
                title =
                    if (selection.active) {
                        pluralStringResource(R.plurals.selected_count_template, selectedPlaylists.size, selectedPlaylists.size)
                    } else {
                        stringResource(
                            when {
                                isReordering -> R.string.playlists_reorder
                                fixedKind == MediaKind.Videos -> R.string.library_video_playlists
                                fixedKind == MediaKind.Music -> R.string.library_music_playlists
                                else -> R.string.library_playlists_label
                            },
                        )
                    },
                onBack =
                    when {
                        selection.active -> ({ selection = PlaylistSelection() })
                        isReordering -> ({ reordering = false })
                        else -> onBackClick
                    },
                actions = {
                    if (isReordering) {
                        TextButton(onClick = { reordering = false }) { Text(stringResource(R.string.done)) }
                    } else if (!selection.active) {
                        if (visiblePlaylists.size > 1) {
                            IconButton(onClick = { selection = PlaylistSelection(active = true) }) {
                                Icon(Icons.Default.Checklist, contentDescription = stringResource(R.string.select_videos))
                            }
                        }
                        if (listOrder == PlaylistListOrder.CUSTOM) {
                            IconButton(onClick = { reordering = true }) {
                                Icon(Icons.Rounded.SwapVert, contentDescription = stringResource(R.string.playlists_reorder))
                            }
                        }
                        IconButton(onClick = { viewModel.setCompactLayout(music = contentKind == MediaKind.Music, compact = !compact) }) {
                            Icon(
                                imageVector = if (compact) Icons.Rounded.GridView else Icons.Rounded.ViewAgenda,
                                contentDescription =
                                    stringResource(if (compact) R.string.playlists_show_grid else R.string.playlists_show_list),
                            )
                        }
                    }
                },
            )
        },
    ) { paddingValues ->
        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(paddingValues),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!isReordering && contentKind != null) {
                    PlaylistLibraryFilterRow(
                        selectedKind = contentKind,
                        onKindSelected = ::selectKind,
                        showKinds = fixedKind == null,
                        selectedOwnership = ownershipFilter,
                        onOwnershipSelected = { ownershipFilter = it },
                        selectedOrder = listOrder,
                        onOrderSelected = viewModel::setListOrder,
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when {
                        isLoading || contentKind == null -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }

                        isReordering -> {
                            PlaylistsReorderList(
                                playlists =
                                    remember(ownedPlaylists, savedPlaylists) {
                                        orderedPlaylists(
                                            ownedPlaylists,
                                            savedPlaylists,
                                            PlaylistOwnershipFilter.All,
                                            PlaylistListOrder.CUSTOM,
                                        )
                                    },
                                isMusic = contentKind == MediaKind.Music,
                                onOrderChanged = viewModel::reorderPlaylists,
                            )
                        }

                        else -> {
                            PlaylistsGrid(
                                kind = contentKind,
                                playlists = visiblePlaylists,
                                ownedMusicIds = ownedMusicPlaylistIds,
                                accountOwnIds = accountOwnIds,
                                movableIds = movableIds,
                                compact = compact,
                                compactCards = compactCards,
                                cardColour = cardColour,
                                selection = selection,
                                actions =
                                    remember(onVideoPlaylistClick, onMusicPlaylistClick, onPlayPlaylist) {
                                        PlaylistsGridActions(
                                            onVideoClick = onVideoPlaylistClick,
                                            onMusicClick = onMusicPlaylistClick,
                                            onVideoDelete = { videoToDelete = it },
                                            onMusicDownload = musicViewModel::downloadPlaylist,
                                            onMusicRename = { musicToRename = it },
                                            onMusicDelete = { musicToDelete = it },
                                            onSelect = { selection = selection.toggled(it.id) },
                                            onPlay = onPlayPlaylist,
                                            onMoveToAccount = { playlist ->
                                                viewModel.moveToAccount(playlist, music = contentKind == MediaKind.Music) { moved ->
                                                    val message =
                                                        if (moved) {
                                                            context.getString(R.string.auth_playlist_moved, playlist.name)
                                                        } else {
                                                            context.getString(R.string.auth_playlist_change_refused)
                                                        }
                                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                        )
                                    },
                            )
                        }
                    }
                }
            }

            PlaylistsSelectionToolbar(
                visible = selectedPlaylists.isNotEmpty(),
                count = selectedPlaylists.size,
                onMerge = { merging = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            if (!isReordering && !selection.active) {
                PlaylistCreationFabMenu(
                    onCreateVideo = { creationTarget = PlaylistCreationTarget.Video },
                    onCreateMusic = { creationTarget = PlaylistCreationTarget.Music },
                    onImport = { importLauncher.launch(PlaylistFileTypes) },
                    onExportAll = { exportLauncher.launch(ExportKind.PLAYLISTS.fileName()) },
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .floatAboveBottomChrome(LocalFlowBottomInsets.current)
                            .padding(FabMenuPadding),
                )
            }
        }
    }

    creationTarget?.let { target ->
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
            onDismiss = { creationTarget = null },
            onConfirm = { name, description ->
                viewModel.createOnAccount(name, description, music = !isVideo, privacy = privacy) {
                    if (isVideo) {
                        viewModel.createPlaylist(name, description)
                    } else {
                        musicViewModel.createPlaylist(name, description)
                    }
                }
                creationTarget = null
            },
        )
    }

    if (merging && selectedPlaylists.isNotEmpty()) {
        MergePlaylistsDialog(
            playlists = selectedPlaylists,
            onDismiss = { merging = false },
            onConfirm = { name, description, deleteOriginals ->
                viewModel.mergePlaylists(
                    PlaylistMergeRequest(
                        playlistIds = selectedPlaylists.map(PlaylistInfo::id),
                        name = name,
                        description = description,
                        isMusic = contentKind == MediaKind.Music,
                        deleteOriginals = deleteOriginals,
                    ),
                )
                merging = false
                selection = PlaylistSelection()
            },
        )
    }

    videoToDelete?.let { playlist ->
        DeleteCollectionDialog(
            collectionName = playlist.name,
            onDismiss = { videoToDelete = null },
            onConfirm = {
                if (playlist.id in
                    accountIds
                ) {
                    viewModel.removeFromAccount(playlist.id, playlist.id in accountOwnIds)
                } else {
                    viewModel.deletePlaylist(playlist.id)
                }
                videoToDelete = null
            },
        )
    }

    musicToDelete?.let { playlist ->
        DeleteCollectionDialog(
            collectionName = playlist.name,
            onDismiss = { musicToDelete = null },
            onConfirm = {
                if (playlist.id in accountIds) {
                    viewModel.removeFromAccount(playlist.id, playlist.id in accountOwnIds)
                } else {
                    musicViewModel.deletePlaylist(playlist.id)
                }
                musicToDelete = null
            },
        )
    }

    musicToRename?.let { playlist ->
        CollectionEditDialog(
            title = stringResource(R.string.rename_playlist_title),
            confirmLabel = stringResource(R.string.action_rename),
            initialName = playlist.name,
            showDescription = false,
            onDismiss = { musicToRename = null },
            onConfirm = { name, _ ->
                if (playlist.id in
                    accountOwnIds
                ) {
                    viewModel.renameOnAccount(playlist.id, name)
                } else {
                    musicViewModel.renamePlaylist(playlist.id, name)
                }
                musicToRename = null
            },
        )
    }
}
