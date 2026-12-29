package io.github.aedev.flow.ui.screens.music

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.audioMusicOnly
import io.github.aedev.flow.innertube.pages.MoodAndGenres
import io.github.aedev.flow.ui.OnTabReselected
import io.github.aedev.flow.ui.TabScrollEventBus
import io.github.aedev.flow.ui.components.layout.LocalFlowBottomInsets
import io.github.aedev.flow.ui.components.layout.LocalFlowSnackbarHostState
import io.github.aedev.flow.ui.components.layout.floatAboveBottomChrome
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.layout.navigation.FlowTab
import io.github.aedev.flow.ui.components.layout.topbar.FlowScrollAwayLayout
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.layout.topbar.rememberFlowScrollAwayState
import io.github.aedev.flow.ui.components.music.section.HomeSectionType
import io.github.aedev.flow.ui.components.music.section.MusicHomeLibrary
import io.github.aedev.flow.ui.components.music.section.musicHomeFeed
import io.github.aedev.flow.ui.components.music.sheet.LocalMusicMenus
import io.github.aedev.flow.ui.components.shared.FlowErrorState
import io.github.aedev.flow.ui.components.shared.FlowPullToRefreshBox
import io.github.aedev.flow.ui.components.shared.MusicScreenShimmerLoading
import io.github.aedev.flow.ui.utils.reachUnderStatusBar
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import java.util.Random

private val FeedBottomClearance = 96.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EnhancedMusicScreen(
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onVideoClick: (MusicTrack) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onSearchClick: () -> Unit = {},
    onRecognizeClick: () -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onMoodsClick: (MoodAndGenres.Item?) -> Unit = {},
    onPlaylistClick: (String) -> Unit = {},
    onAllPlaylistsClick: () -> Unit = {},
    onAllSubscriptionsClick: () -> Unit = {},
    showRecognize: Boolean = true,
    viewModel: MusicViewModel = sharedMusicViewModel(),
    libraryViewModel: MusicHomeLibraryViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val topBarHideOnScroll by remember(context) { PlayerPreferences(context) }
        .topBarHideOnScroll
        .collectAsStateWithLifecycle(initialValue = true)
    val ownPlaylists by libraryViewModel.playlists.collectAsStateWithLifecycle()
    val likedMusic by libraryViewModel.likedMusic.collectAsStateWithLifecycle()
    val librarySongs by libraryViewModel.librarySongs.collectAsStateWithLifecycle()
    val musicSubscriptions by libraryViewModel.subscriptions.collectAsStateWithLifecycle()
    val hiddenShelves by libraryViewModel.hiddenShelves.collectAsStateWithLifecycle()
    val podcasts by libraryViewModel.podcasts.collectAsStateWithLifecycle()
    val continueEpisodes by libraryViewModel.continueEpisodes.collectAsStateWithLifecycle()
    val discovery by libraryViewModel.discovery.collectAsStateWithLifecycle()
    val library =
        remember(
            ownPlaylists,
            likedMusic,
            librarySongs,
            musicSubscriptions,
            hiddenShelves,
            onPlaylistClick,
            onAllPlaylistsClick,
            onAllSubscriptionsClick,
            discovery,
            podcasts,
            continueEpisodes,
        ) {
            MusicHomeLibrary(
                playlists = ownPlaylists,
                likedMusic = likedMusic,
                librarySongs = librarySongs,
                subscriptions = musicSubscriptions,
                hidden = hiddenShelves,
                onPlaylistClick = onPlaylistClick,
                onAllPlaylistsClick = onAllPlaylistsClick,
                onAllSubscriptionsClick = onAllSubscriptionsClick,
                discovery = discovery,
                onDiscoveryShown = libraryViewModel::loadDiscovery,
                podcasts = podcasts,
                continueEpisodes = continueEpisodes,
            )
        }
    val musicListState = rememberLazyListState()
    val quickPicksGridState = rememberLazyGridState()

    // Planner-lite: the brain's maturity decides which sections lead the page —
    // a cold brain has nothing personal to say, a mature one leads with taste.
    val sectionOrder =
        remember(uiState.sessionSeed, uiState.brainMaturity) {
            val defaultOrder = HomeSectionType.entries
            val anchored =
                when (uiState.brainMaturity) {
                    "cold_start" -> {
                        listOf(
                            HomeSectionType.CHARTS,
                            HomeSectionType.MOODS_AND_GENRES,
                            HomeSectionType.NEW_RELEASES,
                        )
                    }

                    "mature" -> {
                        listOf(
                            HomeSectionType.QUICK_PICKS,
                            HomeSectionType.SIMILAR_TO,
                            HomeSectionType.FROM_COMMUNITY,
                        )
                    }

                    else -> {
                        listOf(
                            HomeSectionType.QUICK_PICKS,
                            HomeSectionType.FROM_COMMUNITY,
                            HomeSectionType.DAILY_DISCOVER,
                        )
                    }
                }
            val dynamicPool = defaultOrder - anchored
            anchored + dynamicPool.shuffled(Random(uiState.sessionSeed))
        }

    // Scroll to top and refresh when tapping the music tab while already on this screen
    LaunchedEffect(Unit) {
        TabScrollEventBus.scrollToTopEvents
            .filter { it == "music" }
            .collectLatest {
                musicListState.animateScrollToItem(0)
                TabScrollEventBus.emitScrolledToTop("music")
                viewModel.refresh()
            }
    }
    val musicMenus = LocalMusicMenus.current

    val shellSnackbar = LocalFlowSnackbarHostState.current
    val snackbarHostState = shellSnackbar ?: remember { SnackbarHostState() }
    val refreshFailed = stringResource(R.string.music_refresh_failed)
    val retryLabel = stringResource(R.string.retry)
    LaunchedEffect(viewModel) {
        viewModel.refreshFailures.collectLatest {
            val result = snackbarHostState.showSnackbar(refreshFailed, actionLabel = retryLabel, duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) viewModel.refresh()
        }
    }

    val bottomInsets = LocalFlowBottomInsets.current
    val headerState = rememberFlowScrollAwayState()
    val headerSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    OnTabReselected(FlowTab.Music.route) { headerState.show(headerSpec) }

    Scaffold(
        modifier = Modifier.reachUnderStatusBar(),
        floatingActionButton = {
            if (showRecognize) {
                FloatingActionButton(
                    onClick = onRecognizeClick,
                    modifier = Modifier.floatAboveBottomChrome(bottomInsets),
                ) {
                    Icon(Icons.Rounded.Mic, stringResource(R.string.recognize_music))
                }
            }
        },
        snackbarHost = { if (shellSnackbar == null) SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
    ) { paddingValues ->
        FlowScrollAwayLayout(
            modifier = Modifier.padding(paddingValues),
            state = headerState,
            hideOnScroll = topBarHideOnScroll,
            header = {
                FlowTopBar(
                    title = stringResource(R.string.screen_title_music),
                    actions = {
                        IconButton(onClick = onSearchClick) {
                            Icon(Icons.Outlined.Search, stringResource(R.string.search))
                        }
                    },
                )
            },
        ) { topPadding ->
            val isInitialLoading = uiState.isLoading && uiState.trendingSongs.isEmpty() && uiState.dynamicSections.isEmpty()

            when {
                isInitialLoading -> {
                    MusicScreenShimmerLoading(Modifier.padding(top = topPadding))
                }

                uiState.error != null && uiState.trendingSongs.isEmpty() -> {
                    FlowErrorState(
                        error = uiState.error ?: stringResource(R.string.error_occurred),
                        onRetry = { viewModel.retry() },
                        modifier = Modifier.padding(top = topPadding),
                    )
                }

                else -> {
                    val popularArtists =
                        remember(uiState.trendingSongs, uiState.newReleases) {
                            (uiState.trendingSongs + uiState.newReleases)
                                .distinctBy { it.artist }
                                .take(10)
                        }

                    // Raw concatenation is only the placeholder until the VM's
                    // brain-ranked speed dial lands.
                    val fallbackSpeedDial =
                        remember(uiState.history, uiState.forYouTracks, uiState.listenAgain) {
                            (uiState.history + uiState.forYouTracks + uiState.listenAgain)
                                .audioMusicOnly()
                                .take(26)
                        }
                    val speedDialTracks = uiState.speedDialTracks.ifEmpty { fallbackSpeedDial }
                    val quickPickTracks =
                        remember(uiState.forYouTracks) {
                            uiState.forYouTracks.audioMusicOnly().take(20)
                        }
                    val pullState = rememberPullToRefreshState()

                    FlowPullToRefreshBox(
                        isRefreshing = uiState.isRefreshing || uiState.homeChipPage?.status == MusicHomeChipStatus.REFRESHING,
                        onRefresh = { viewModel.refresh() },
                        state = pullState,
                        indicatorTopPadding = topPadding,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyColumn(
                            state = musicListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(top = topPadding, bottom = flowBottomContentPadding(FeedBottomClearance)),
                        ) {
                            musicHomeFeed(
                                uiState = uiState,
                                sectionOrder = sectionOrder,
                                quickPickTracks = quickPickTracks,
                                speedDialTracks = speedDialTracks,
                                popularArtists = popularArtists,
                                library = library,
                                quickPicksGridState = quickPicksGridState,
                                onSongClick = onSongClick,
                                onVideoClick = onVideoClick,
                                onArtistClick = onArtistClick,
                                onAlbumClick = onAlbumClick,
                                onMoodsClick = onMoodsClick,
                                onChipToggle = { viewModel.setHomeChip(it) },
                                onTrackMenu = musicMenus::openSong,
                                onCollectionMenu = musicMenus::openCollection,
                                onLoadMore = { viewModel.loadMoreHomeContent() },
                                onChipRetry = { viewModel.retryHomeChip() },
                                onChipLoadMore = { viewModel.loadMoreHomeChip() },
                                onShelfEnd = viewModel::growHomeShelf,
                            )
                        }
                    }
                }
            }
        }
    }
}
