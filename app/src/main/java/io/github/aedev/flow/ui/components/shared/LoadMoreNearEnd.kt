package io.github.aedev.flow.ui.components.shared

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

private const val PAGE_AHEAD_ITEMS = 4

/** Asks for the next page once the list is within a few rows of its end and [canLoad]. */
@Composable
fun LoadMoreNearEnd(
    listState: LazyListState,
    loadedCount: Int,
    canLoad: Boolean,
    onLoadMore: () -> Unit,
) {
    val nearEnd by remember {
        derivedStateOf {
            (
                listState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            ) >= listState.layoutInfo.totalItemsCount - PAGE_AHEAD_ITEMS
        }
    }
    LaunchedEffect(nearEnd, loadedCount, canLoad) {
        if (nearEnd && canLoad) onLoadMore()
    }
}
