package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.distinctByNonBlankKeyOrSelf

internal fun HomeUiState.withUniqueLazyContent(): HomeUiState {
    val uniqueVideos = videos.distinctByNonBlankKeyOrSelf(Video::id)
    val uniqueShorts = shorts.distinctByNonBlankKeyOrSelf(Video::id)
    val uniqueHistory = continueWatchingVideos.distinctByNonBlankKeyOrSelf(VideoHistoryEntry::videoId)
    return if (
        uniqueVideos === videos &&
        uniqueShorts === shorts &&
        uniqueHistory === continueWatchingVideos
    ) {
        this
    } else {
        copy(
            videos = uniqueVideos,
            shorts = uniqueShorts,
            continueWatchingVideos = uniqueHistory,
        )
    }
}

/** The state after a load that brought no videos: a feed already on screen stays, an empty page carries [error]. */
internal fun HomeUiState.settledWithoutFeed(error: String): HomeUiState =
    if (isFlowFeed && videos.isNotEmpty()) {
        copy(isLoading = false, isRefreshing = false, error = null)
    } else {
        copy(isLoading = false, isRefreshing = false, hasMorePages = false, isFlowFeed = false, error = error)
    }
