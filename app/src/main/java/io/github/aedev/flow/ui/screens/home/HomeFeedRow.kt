package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video

/** One slot of the home grid: a video card, or one of the two shelves that own a whole row. */
internal sealed interface HomeFeedRow {
    val key: String

    data class VideoCard(
        val video: Video,
    ) : HomeFeedRow {
        override val key: String get() = video.id
    }

    data object ContinueWatching : HomeFeedRow {
        override val key: String = "continue_watching_shelf"
    }

    data object Shorts : HomeFeedRow {
        override val key: String = "shorts_shelf"
    }

    data object Posts : HomeFeedRow {
        override val key: String = "posts_shelf"
    }

    val spansRow: Boolean get() = this !is VideoCard
}

/**
 * The shelves span every column, so they go in after whole rows only; anywhere else the row above them would render
 * with holes in it. Posts, which only the account feed has, sit [POSTS_AFTER_ROWS] rows further down, or last.
 */
internal fun homeFeedRows(
    videos: List<Video>,
    columns: Int,
    showContinueWatching: Boolean,
    showShorts: Boolean,
    showPosts: Boolean = false,
): List<HomeFeedRow> {
    if (videos.isEmpty()) return emptyList()
    val perRow = columns.coerceAtLeast(1)
    val firstRun = perRow.coerceAtMost(videos.size)
    val postsAt = (perRow * (POSTS_AFTER_ROWS + 1)).coerceAtMost(videos.size)
    return buildList {
        videos.take(firstRun).mapTo(this, HomeFeedRow::VideoCard)
        if (showContinueWatching) add(HomeFeedRow.ContinueWatching)
        if (showShorts) add(HomeFeedRow.Shorts)
        videos.subList(firstRun, postsAt).mapTo(this, HomeFeedRow::VideoCard)
        if (showPosts) add(HomeFeedRow.Posts)
        videos.drop(postsAt).mapTo(this, HomeFeedRow::VideoCard)
    }
}

private const val POSTS_AFTER_ROWS = 3
