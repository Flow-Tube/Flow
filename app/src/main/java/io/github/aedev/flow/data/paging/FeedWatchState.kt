package io.github.aedev.flow.data.paging

import androidx.paging.PagingData
import androidx.paging.filter
import io.github.aedev.flow.data.local.WatchState
import io.github.aedev.flow.data.local.WatchedThreshold
import io.github.aedev.flow.data.local.dao.WatchProgress
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.videoOrNull

/**
 * Every history row past the user's watched line, read both ways: whether a card counts as a Short
 * decides which line applies (#979), and the row alone does not know how the card was listed.
 */
data class WatchedIds(
    val asVideo: Set<String> = emptySet(),
    val asShort: Set<String> = emptySet(),
) {
    fun isWatched(video: Video): Boolean = video.id in (if (video.isShort) asShort else asVideo)

    companion object {
        fun of(
            progress: List<WatchProgress>,
            threshold: WatchedThreshold,
            countImported: Boolean,
        ): WatchedIds =
            WatchedIds(
                asVideo = progress.filter { it.isWatched(false, threshold, countImported) }.mapTo(HashSet()) { it.videoId },
                asShort = progress.filter { it.isWatched(true, threshold, countImported) }.mapTo(HashSet()) { it.videoId },
            )
    }
}

/** Only videos and Shorts have a watched state; anything else on a feed page stays whatever [state] is. */
internal fun FeedItem.keptBy(
    state: WatchState,
    isWatched: (Video) -> Boolean,
): Boolean {
    if (state == WatchState.ANY) return true
    val video = videoOrNull() ?: return true
    return isWatched(video) == (state == WatchState.WATCHED)
}

/** Loaded feed items without the ones whose watched state changed since they loaded. */
internal fun PagingData<FeedItem>.withWatchState(
    state: WatchState,
    watched: WatchedIds,
): PagingData<FeedItem> {
    if (state == WatchState.ANY) return this
    return filter { item -> item.keptBy(state, watched::isWatched) }
}
