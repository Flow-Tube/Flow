package io.github.aedev.flow.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.components.layout.flowBottomContentPadding
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.rememberFeedGridLayout
import io.github.aedev.flow.ui.components.shared.AccountRefreshBox
import io.github.aedev.flow.ui.components.shared.FlowEmptyState
import io.github.aedev.flow.ui.components.shared.MediaShortCard
import io.github.aedev.flow.ui.components.shared.ShortCardDefaults
import io.github.aedev.flow.ui.utils.StayAtStart
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

private val GridPadding = 16.dp
private const val LOAD_MORE_AHEAD = 12

@Composable
fun SavedShortsGridScreen(
    onBackClick: () -> Unit,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SavedShortsViewModel = hiltViewModel(),
) {
    val savedShorts by viewModel.savedShorts.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0.dp),
        topBar = {
            FlowTopBar(
                title = stringResource(R.string.library_saved_shorts_label),
                onBack = onBackClick,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (savedShorts.isEmpty()) {
            FlowEmptyState(
                modifier = Modifier.padding(padding),
                title = stringResource(R.string.empty_saved_shorts),
                icon = Icons.Default.PlayArrow,
            )
        } else {
            AccountRefreshBox(setOf(AccountList.SAVED_SHORTS), Modifier.padding(padding)) {
                BoxWithConstraints {
                    val sidePadding = ShortCardDefaults.gridPadding(rememberFeedGridLayout(maxWidth), compactPadding = GridPadding)
                    val gridState = rememberLazyGridState()
                    gridState.StayAtStart(savedShorts.first().id)
                    LaunchedEffect(gridState, viewModel) {
                        snapshotFlow {
                            val layout = gridState.layoutInfo
                            (layout.visibleItemsInfo.lastOrNull()?.index ?: 0) >= layout.totalItemsCount - LOAD_MORE_AHEAD
                        }.combine(viewModel.savedShorts) { nearEnd, shorts -> nearEnd to shorts.size }
                            .distinctUntilChanged()
                            .collect { (nearEnd, _) -> if (nearEnd) viewModel.loadMore() }
                    }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(ShortCardDefaults.gridMinWidth()),
                        contentPadding =
                            PaddingValues(
                                start = sidePadding,
                                top = GridPadding,
                                end = sidePadding,
                                bottom = flowBottomContentPadding(GridPadding),
                            ),
                        horizontalArrangement = Arrangement.spacedBy(ShortCardDefaults.Spacing),
                        verticalArrangement = Arrangement.spacedBy(ShortCardDefaults.Spacing),
                    ) {
                        items(
                            items = savedShorts,
                            key = Video::id,
                            contentType = { "short" },
                        ) { video ->
                            MediaShortCard(
                                video = video,
                                onClick = { onVideoClick(video.id) },
                                modifier = Modifier.fillMaxSize(),
                                removableFromSavedShorts = true,
                            )
                        }
                    }
                }
            }
        }
    }
}
