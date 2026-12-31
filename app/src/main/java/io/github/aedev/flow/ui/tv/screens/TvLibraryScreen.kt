package io.github.aedev.flow.ui.tv.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.DownloadedTrack
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.video.DownloadedVideo
import io.github.aedev.flow.ui.OnTabReselected
import io.github.aedev.flow.ui.TabScrollEventBus
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.layout.navigation.FlowTab
import io.github.aedev.flow.ui.components.library.LibrarySection
import io.github.aedev.flow.ui.components.shared.AccountRefreshBox
import io.github.aedev.flow.ui.components.shared.AccountRefreshViewModel
import io.github.aedev.flow.ui.components.shared.DpadAccountRefreshAction
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.MediaKind
import io.github.aedev.flow.ui.screens.library.LibraryViewModel
import io.github.aedev.flow.ui.screens.library.ShelfAccountLists
import io.github.aedev.flow.ui.screens.library.libraryShelves
import io.github.aedev.flow.ui.screens.library.visibleContentSections
import io.github.aedev.flow.ui.tv.components.TvScreenFrame

/** Local media and saved Shorts stay off TV, as the July redesign decided. */
private val NOT_ON_TV = setOf(LibrarySection.LOCAL_MEDIA, LibrarySection.SAVED_SHORTS)

private val ShelfSpacing = 24.dp

/**
 * TV Library: the phone's shelves for every section the user shows (#1336), each title opening the
 * section's own page, from the same LibraryViewModel. Selecting Library on the rail again scrolls up and reads the
 * signed-in account's lists again.
 */
@Composable
fun TvLibraryScreen(
    onVideoClick: (Video) -> Unit,
    onHistoryVideoClick: (Video) -> Unit,
    onMusicClick: (MusicTrack, List<MusicTrack>, String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPlaylists: (MediaKind?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenMusicPlaylist: (String) -> Unit,
    onOpenDownloads: () -> Unit,
    onDownloadedVideoClick: (List<DownloadedVideo>, Int) -> Unit,
    onDownloadedMusicClick: (List<DownloadedTrack>, Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
    accountRefresh: AccountRefreshViewModel = hiltViewModel(),
) {
    val separatePlaylistKinds by viewModel.separatePlaylistKinds.collectAsStateWithLifecycle()
    val isLibraryEmpty by viewModel.isLibraryEmpty.collectAsStateWithLifecycle()
    val hiddenSections by viewModel.hiddenSections.collectAsStateWithLifecycle()

    val isSignedIn by accountRefresh.isSignedIn.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    OnTabReselected(FlowTab.Library.route) {
        listState.animateScrollToItem(0)
        TabScrollEventBus.emitScrolledToTop(FlowTab.Library.route)
        if (isSignedIn) accountRefresh.refresh(ShelfAccountLists, playlists = true, page = null)
    }

    TvScreenFrame(modifier = modifier) {
        AccountRefreshBox(ShelfAccountLists, Modifier.fillMaxSize(), playlists = true) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = flowBottomContentPadding(extra = 24.dp)),
                verticalArrangement = Arrangement.spacedBy(ShelfSpacing),
            ) {
                val hidden = hiddenSections ?: return@LazyColumn
                if (isLibraryEmpty) {
                    item(key = "library-empty", contentType = "empty") {
                        FlowEmptyState(
                            title = stringResource(R.string.library_empty_title),
                            subtitle = stringResource(R.string.library_empty_body),
                            icon = Icons.Outlined.VideoLibrary,
                        )
                    }
                    return@LazyColumn
                }
                if (isSignedIn) {
                    item(key = "library-refresh", contentType = "refresh") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                            DpadAccountRefreshAction(ShelfAccountLists, playlists = true)
                        }
                    }
                }
                libraryShelves(
                    viewModel = viewModel,
                    sections = visibleContentSections(hidden, separatePlaylistKinds, shortsEnabled = false).filterNot { it in NOT_ON_TV },
                    onOpenSection = { section ->
                        when (section) {
                            LibrarySection.HISTORY -> onOpenHistory()
                            LibrarySection.PLAYLISTS -> onOpenPlaylists(null)
                            LibrarySection.VIDEO_PLAYLISTS -> onOpenPlaylists(MediaKind.Videos)
                            LibrarySection.MUSIC_PLAYLISTS -> onOpenPlaylists(MediaKind.Music)
                            LibrarySection.WATCH_LATER -> onOpenPlaylist(PlaylistRepository.WATCH_LATER_ID)
                            LibrarySection.LIKED_VIDEOS -> onOpenPlaylist(PlaylistRepository.LIKED_VIDEOS_ID)
                            LibrarySection.LIKED_MUSIC -> onOpenMusicPlaylist(PlaylistRepository.LIKED_MUSIC_ID)
                            LibrarySection.DOWNLOADS -> onOpenDownloads()
                            else -> Unit
                        }
                    },
                    onVideoClick = onVideoClick,
                    onHistoryVideoClick = onHistoryVideoClick,
                    onMusicClick = onMusicClick,
                    onPlaylistClick = onOpenPlaylist,
                    onMusicPlaylistClick = onOpenMusicPlaylist,
                    onDownloadedVideoClick = onDownloadedVideoClick,
                    onDownloadedMusicClick = onDownloadedMusicClick,
                    onSavedShortClick = onVideoClick,
                )
            }
        }
    }
}
