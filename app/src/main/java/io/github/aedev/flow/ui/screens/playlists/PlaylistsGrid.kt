package io.github.aedev.flow.ui.screens.playlists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import io.github.aedev.flow.ui.components.PlaylistCard
import io.github.aedev.flow.ui.components.PlaylistCardLayout
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.library.MusicPlaylistLibraryCard
import io.github.aedev.flow.ui.components.library.libraryGridLayoutFor
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.MediaKind

private val GridCellMinWidth = 160.dp
private val CompactCellMinWidth = 360.dp
private val GridSpacing = 16.dp
private val GridSidePadding = 16.dp
private val GridTopPadding = 8.dp
private val CardSpacing = 8.dp

internal class PlaylistsGridActions(
    val onVideoClick: (PlaylistInfo) -> Unit,
    val onMusicClick: (PlaylistInfo) -> Unit,
    val onVideoDelete: (PlaylistInfo) -> Unit,
    val onMusicDownload: (PlaylistInfo) -> Unit,
    val onMusicRename: (PlaylistInfo) -> Unit,
    val onMusicDelete: (PlaylistInfo) -> Unit,
    val onSelect: (PlaylistInfo) -> Unit,
    val onPlay: ((PlaylistInfo) -> Unit)? = null,
    val onMoveToAccount: (PlaylistInfo) -> Unit = {},
)

/** A list resting at its top shows a playlist that arrives above; left alone, the grid keeps to the row it was on. */
@Composable
private fun LazyGridState.StayAtTop(firstId: String?) {
    remember(firstId) {
        val atTop = Snapshot.withoutReadObservation { firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 }
        if (atTop) requestScrollToItem(0)
    }
}

@Composable
internal fun PlaylistsGrid(
    kind: MediaKind,
    playlists: List<PlaylistInfo>,
    ownedMusicIds: Set<String>,
    compact: Boolean,
    actions: PlaylistsGridActions,
    compactCards: Boolean = false,
    cardColour: PlaylistCardColour = PlaylistCardColour.ARTWORK,
    selection: PlaylistSelection = PlaylistSelection(),
    /** The account's own YouTube playlists, which can be renamed like Flow's. */
    accountOwnIds: Set<String> = emptySet(),
    movableIds: Set<String> = emptySet(),
) {
    val cards = compact && compactCards
    val gridState = rememberLazyGridState()
    if (accountOwnIds.isNotEmpty()) gridState.StayAtTop(playlists.firstOrNull()?.id)
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val videoGrid = remember(maxWidth) { libraryGridLayoutFor(maxWidth) }
        val videoCards = !compact && kind == MediaKind.Videos && videoGrid.isGrid
        val sidePadding =
            when {
                cards -> GridSidePadding
                compact -> 0.dp
                videoCards -> videoGrid.padding
                else -> GridSidePadding
            }
        val partialRows = remember(playlists.size, videoGrid) { videoGrid.partialRows(playlists.size) }
        LazyVerticalGrid(
            state = gridState,
            columns =
                when {
                    compact -> GridCells.Adaptive(CompactCellMinWidth)
                    videoCards -> GridCells.Fixed(videoGrid.columns)
                    else -> GridCells.Adaptive(GridCellMinWidth)
                },
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = sidePadding,
                    top = GridTopPadding,
                    end = sidePadding,
                    bottom = flowBottomContentPadding(),
                ),
            verticalArrangement =
                Arrangement.spacedBy(
                    when {
                        cards -> CardSpacing
                        compact -> 0.dp
                        else -> GridSpacing
                    },
                ),
            horizontalArrangement =
                Arrangement.spacedBy(
                    when {
                        cards -> CardSpacing
                        videoCards -> videoGrid.spacing
                        else -> GridSpacing
                    },
                ),
        ) {
            when {
                playlists.isEmpty() -> {
                    emptyPlaylists(kind)
                }

                compact -> {
                    compactPlaylists(kind, playlists, ownedMusicIds, accountOwnIds, movableIds, actions, cards, cardColour, selection)
                }

                kind == MediaKind.Videos -> {
                    videoPlaylistCards(playlists, videoCards, partialRows, movableIds, actions, selection)
                }

                else -> {
                    musicPlaylistCards(playlists, ownedMusicIds, accountOwnIds, movableIds, actions, selection)
                }
            }
        }
    }
}

private fun LazyGridScope.emptyPlaylists(kind: MediaKind) {
    item(
        key = if (kind == MediaKind.Videos) "empty-video-playlists" else "empty-music-playlists",
        span = { GridItemSpan(maxLineSpan) },
        contentType = "empty",
    ) {
        if (kind == MediaKind.Videos) {
            FlowEmptyState(
                title = stringResource(R.string.no_playlists_found),
                icon = Icons.AutoMirrored.Outlined.PlaylistPlay,
            )
        } else {
            FlowEmptyState(
                title = stringResource(R.string.empty_music_playlists),
                icon = Icons.Default.MusicNote,
            )
        }
    }
}

private fun LazyGridScope.compactPlaylists(
    kind: MediaKind,
    playlists: List<PlaylistInfo>,
    ownedMusicIds: Set<String>,
    accountOwnIds: Set<String>,
    movableIds: Set<String>,
    actions: PlaylistsGridActions,
    cards: Boolean,
    cardColour: PlaylistCardColour,
    selection: PlaylistSelection,
) {
    val isMusic = kind == MediaKind.Music
    items(
        items = playlists,
        key = { "${kind.name}-compact-${it.id}" },
        contentType = { if (cards) "card-playlist" else "compact-playlist" },
    ) { playlist ->
        val isOwned = playlist.id in ownedMusicIds
        val selected = selection.stateOf(playlist.id)
        val onClick = {
            when {
                selection.active -> actions.onSelect(playlist)
                isMusic -> actions.onMusicClick(playlist)
                else -> actions.onVideoClick(playlist)
            }
        }
        val onSelect = if (selection.active) null else ({ actions.onSelect(playlist) })
        val menu: @Composable (Color?) -> Unit = { tint ->
            PlaylistRowMenuButton(
                onDownload = if (isMusic && isOwned) ({ actions.onMusicDownload(playlist) }) else null,
                onRename = if (isMusic && (isOwned || playlist.id in accountOwnIds)) ({ actions.onMusicRename(playlist) }) else null,
                onDelete = { if (isMusic) actions.onMusicDelete(playlist) else actions.onVideoDelete(playlist) },
                onMoveToAccount = if (playlist.id in movableIds) ({ actions.onMoveToAccount(playlist) }) else null,
                moveLabel = if (isMusic) R.string.auth_playlist_move_music else R.string.auth_playlist_move_video,
                onSelect = onSelect,
                tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (cards) {
            PlaylistCardRow(
                playlist = playlist,
                isMusic = isMusic,
                onClick = onClick,
                onLongClick = onSelect,
                onPlay = actions.onPlay?.takeUnless { selection.active }?.let { play -> { play(playlist) } },
                colour = cardColour,
                trailing = { tint ->
                    if (selected != null) PlaylistSelectionBox(selected, onClick, tint) else menu(tint)
                },
            )
        } else {
            PlaylistCompactRow(
                playlist = playlist,
                isMusic = isMusic,
                onClick = onClick,
                onLongClick = onSelect,
                selected = selected,
                trailing = if (selection.active) null else ({ menu(null) }),
            )
        }
    }
}

private fun LazyGridScope.videoPlaylistCards(
    playlists: List<PlaylistInfo>,
    videoCards: Boolean,
    partialRows: Collection<Int>,
    movableIds: Set<String>,
    actions: PlaylistsGridActions,
    selection: PlaylistSelection,
) {
    itemsIndexed(
        items = playlists,
        key = { _, playlist -> "video-${playlist.id}" },
        contentType = { _, _ -> "video-playlist" },
        span = { index, _ ->
            GridItemSpan(if (videoCards && index !in partialRows) 1 else maxLineSpan)
        },
    ) { index, playlist ->
        PlaylistCard(
            playlist = playlist,
            onClick = { if (selection.active) actions.onSelect(playlist) else actions.onVideoClick(playlist) },
            onSelect = if (selection.active) null else ({ actions.onSelect(playlist) }),
            selected = selection.stateOf(playlist.id),
            onDeleteClick = { actions.onVideoDelete(playlist) },
            onMoveToAccount = if (playlist.id in movableIds) ({ actions.onMoveToAccount(playlist) }) else null,
            layout =
                if (videoCards && index !in partialRows) {
                    PlaylistCardLayout.SHELF
                } else {
                    PlaylistCardLayout.LIST
                },
            useInternalPadding = false,
        )
    }
}

private fun LazyGridScope.musicPlaylistCards(
    playlists: List<PlaylistInfo>,
    ownedMusicIds: Set<String>,
    accountOwnIds: Set<String>,
    movableIds: Set<String>,
    actions: PlaylistsGridActions,
    selection: PlaylistSelection,
) {
    items(
        items = playlists,
        key = { "music-${it.id}" },
        contentType = { "music-playlist" },
    ) { playlist ->
        val isOwned = playlist.id in ownedMusicIds
        MusicPlaylistLibraryCard(
            playlist = playlist,
            onClick = { if (selection.active) actions.onSelect(playlist) else actions.onMusicClick(playlist) },
            onSelect = { actions.onSelect(playlist) },
            selected = selection.stateOf(playlist.id),
            onDownload = if (isOwned) ({ actions.onMusicDownload(playlist) }) else null,
            onRename = if (isOwned || playlist.id in accountOwnIds) ({ actions.onMusicRename(playlist) }) else null,
            onDelete = { actions.onMusicDelete(playlist) },
            onMoveToAccount = if (playlist.id in movableIds) ({ actions.onMoveToAccount(playlist) }) else null,
        )
    }
}
