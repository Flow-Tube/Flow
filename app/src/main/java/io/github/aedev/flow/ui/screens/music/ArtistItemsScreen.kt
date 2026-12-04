package io.github.aedev.flow.ui.screens.music

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.AlbumItem
import io.github.aedev.flow.innertube.models.ArtistItem
import io.github.aedev.flow.innertube.models.PlaylistItem
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.music.item.MusicCardOverflowButton
import io.github.aedev.flow.ui.components.music.item.MusicCollectionCard
import io.github.aedev.flow.ui.components.music.item.MusicTrackItem
import io.github.aedev.flow.ui.components.music.sheet.LocalMusicMenus
import io.github.aedev.flow.ui.components.music.sheet.toCollectionActionItem
import io.github.aedev.flow.ui.components.shared.FlowFeedProgress
import io.github.aedev.flow.ui.components.shared.FlowLoadingIndicator
import io.github.aedev.flow.ui.components.shared.flowArtistShape

private val GridCellMinWidth = 150.dp
private const val LOAD_MORE_THRESHOLD = 5

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistItemsScreen(
    browseId: String,
    params: String?,
    onBackClick: () -> Unit,
    onPlayTracks: (tracks: List<MusicTrack>, index: Int) -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    viewModel: MusicViewModel = sharedMusicViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val artistItemsPage = uiState.artistItemsPage
    val isLoading = uiState.isArtistItemsLoading
    val isMoreLoading = uiState.isMoreLoading
    val musicMenus = LocalMusicMenus.current

    LaunchedEffect(browseId, params) {
        viewModel.loadArtistItems(browseId, params)
    }

    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()

    fun loadMoreIfNearEnd(lastVisibleIndex: Int?) {
        if (lastVisibleIndex != null && artistItemsPage != null && artistItemsPage.continuation != null && !isMoreLoading &&
            lastVisibleIndex >= artistItemsPage.items.size - LOAD_MORE_THRESHOLD
        ) {
            viewModel.loadMoreArtistItems()
        }
    }

    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.collect { index -> loadMoreIfNearEnd(index) }
    }

    LaunchedEffect(lazyGridState) {
        snapshotFlow {
            lazyGridState.layoutInfo.visibleItemsInfo
                .lastOrNull()
                ?.index
        }.collect { index -> loadMoreIfNearEnd(index) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            FlowTopBar(
                title = artistItemsPage?.title ?: "",
                onBack = onBackClick,
            )
        },
    ) { padding ->
        Box(
            modifier =
                Modifier
                    .padding(padding)
                    .fillMaxSize(),
        ) {
            if (isLoading) {
                FlowLoadingIndicator()
            } else if (artistItemsPage != null) {
                val tracks =
                    remember(artistItemsPage.items) { artistItemsPage.items.filterIsInstance<SongItem>().map(::convertSongToMusicTrack) }
                if (artistItemsPage.items.firstOrNull() is SongItem) {
                    LazyColumn(
                        state = lazyListState,
                        contentPadding = PaddingValues(bottom = flowBottomContentPadding()),
                    ) {
                        item(key = "songs_actions") {
                            ArtistSongsActions(
                                count = tracks.size,
                                onPlay = { onPlayTracks(tracks, 0) },
                                onShuffle = { onPlayTracks(tracks.shuffled(), 0) },
                            )
                        }
                        itemsIndexed(tracks, key = { _, track -> track.videoId }) { index, track ->
                            MusicTrackItem(
                                track = track,
                                isDownloaded = uiState.downloadedTrackIds.contains(track.videoId),
                                onClick = { onPlayTracks(tracks, index) },
                                onLongClick = { musicMenus.openSong(track) },
                                onMenuClick = { musicMenus.openSong(track) },
                            )
                        }
                        if (isMoreLoading) {
                            item(key = "more_loading") { FlowFeedProgress() }
                        }
                    }
                } else {
                    val artistShape = flowArtistShape()
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(GridCellMinWidth),
                        state = lazyGridState,
                        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = flowBottomContentPadding()),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(artistItemsPage.items, key = { it.id }) { item ->
                            val onAction: (() -> Unit)? =
                                when (item) {
                                    is AlbumItem, is PlaylistItem -> ({ item.toCollectionActionItem()?.let(musicMenus::openCollection) })
                                    else -> null
                                }
                            MusicCollectionCard(
                                title = item.title,
                                subtitle = item.cardSubtitle(),
                                thumbnailUrl = item.thumbnail,
                                fillMaxWidth = true,
                                shape = if (item is ArtistItem) artistShape else MaterialTheme.shapes.large,
                                horizontalAlignment = if (item is ArtistItem) Alignment.CenterHorizontally else Alignment.Start,
                                onLongClick = onAction,
                                trailingContent = onAction?.let { action -> { MusicCardOverflowButton(onClick = action) } },
                                onClick = {
                                    when (item) {
                                        is AlbumItem -> onAlbumClick(item.id)
                                        is ArtistItem -> onArtistClick(item.id)
                                        is PlaylistItem -> onPlaylistClick(item.id)
                                        is SongItem -> onPlayTracks(tracks, tracks.indexOfFirst { it.videoId == item.id }.coerceAtLeast(0))
                                    }
                                },
                            )
                        }
                        if (isMoreLoading) {
                            item(key = "more_loading") { FlowFeedProgress() }
                        }
                    }
                }
            }
        }
    }
}

/** Play and Shuffle over a list of songs, with how many there are. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ArtistSongsActions(
    count: Int,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
) {
    val height = ButtonDefaults.MinHeight
    Column(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp)) {
        Text(
            text = pluralStringResource(R.plurals.songs_count_template, count, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
        )
        ButtonGroup(overflowIndicator = {}, modifier = Modifier.fillMaxWidth()) {
            customItem({
                val interaction = remember { MutableInteractionSource() }
                Button(
                    onClick = onPlay,
                    shapes = ButtonDefaults.shapesFor(height),
                    interactionSource = interaction,
                    contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
                    modifier = Modifier.weight(1f).heightIn(min = height).animateWidth(interaction),
                ) { ActionLabel(Icons.Rounded.PlayArrow, stringResource(R.string.play), height) }
            }) {}
            customItem({
                val interaction = remember { MutableInteractionSource() }
                FilledTonalButton(
                    onClick = onShuffle,
                    shapes = ButtonDefaults.shapesFor(height),
                    interactionSource = interaction,
                    contentPadding = ButtonDefaults.contentPaddingFor(height, hasStartIcon = true),
                    modifier = Modifier.weight(1f).heightIn(min = height).animateWidth(interaction),
                ) { ActionLabel(Icons.Rounded.Shuffle, stringResource(R.string.shuffle), height) }
            }) {}
        }
    }
}

@Composable
private fun ActionLabel(
    icon: ImageVector,
    label: String,
    height: Dp,
) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
    Spacer(modifier = Modifier.width(ButtonDefaults.iconSpacingFor(height)))
    Text(text = label, style = ButtonDefaults.textStyleFor(height))
}

@Composable
private fun YTItem.cardSubtitle(): String =
    when (this) {
        is AlbumItem -> {
            val artistOrAlbum = artists?.firstOrNull()?.name ?: stringResource(R.string.album_label)
            stringResource(R.string.year_artist_template, year ?: "", artistOrAlbum)
        }

        is ArtistItem -> {
            stringResource(R.string.subtitle_artist)
        }

        is PlaylistItem -> {
            stringResource(R.string.subtitle_playlist_template, author?.name ?: "")
        }

        is SongItem -> {
            artists.joinToString { it.name }
        }
    }
