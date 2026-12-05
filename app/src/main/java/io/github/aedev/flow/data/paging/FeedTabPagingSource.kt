package io.github.aedev.flow.data.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import io.github.aedev.flow.data.contentfilter.isMembersOnly
import io.github.aedev.flow.data.local.WatchState
import io.github.aedev.flow.data.model.DistinctKeyTracker
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.channel.ChannelTabContent
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.videoOrNull
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

/**
 * Any paged feed of [FeedItem] behind a browseId and a params token — a channel tab, or an explore
 * destination's shelf "see all". One source for all of them because they parse to the same
 * [ChannelTabContent]; what differs is the params token, which the response itself supplied.
 *
 * @param sortToken a chip from the tab's own sort bar. A chip token already encodes the channel, so
 *   with one chosen it *is* the first page rather than a filter applied to one.
 * @param onPageLoaded reports the sort bar and the resolved owner back once, so the screen can render
 *   chips without a second browse.
 *
 * @param watchState the watched filter, applied here because YouTube has none: a page it thins out
 *   reads on, up to [MAX_REQUESTS_PER_LOAD] requests, rather than reaching the grid nearly empty.
 * @param hideMembersOnly leaves out members-only videos, reading on the same way (#2575).
 *
 * The list ends when a page hands back the token it was loaded with, which Paging refuses as a key,
 * or after [MAX_EMPTY_LOADS] loads in a row that added nothing new.
 */
class FeedTabPagingSource(
    private val browseId: String,
    private val params: String,
    private val kind: ChannelTabKind,
    private val sortToken: String? = null,
    private var owner: FeedItemOwner = FeedItemOwner(id = browseId),
    private val onPageLoaded: (ChannelTabContent) -> Unit = {},
    private val loadPage: FeedTabPageLoader =
        FeedTabPageLoader { continuation, pageOwner ->
            if (continuation != null) {
                YouTube.channelTabContinuation(continuation, pageOwner, kind)
            } else {
                YouTube.channelTab(browseId, params, pageOwner, kind)
            }
        },
    private val loadContext: CoroutineContext = PerformanceDispatcher.networkIO,
    private val watchState: WatchState = WatchState.ANY,
    private val watchedVideos: WatchedVideoLookup = WatchedVideoLookup { emptySet() },
    private val hideMembersOnly: Boolean = false,
) : PagingSource<String, FeedItem>() {
    private val seen = DistinctKeyTracker()
    private var emptyLoadsInARow = 0

    override fun getRefreshKey(state: PagingState<String, FeedItem>): String? = null

    override suspend fun load(params: LoadParams<String>): LoadResult<String, FeedItem> =
        withContext(loadContext) {
            val results = mutableListOf<FeedItem>()
            var requested = params.key ?: sortToken
            var requests = 0
            do {
                // A failed refill keeps what it already kept and hands the failed token on: those items
                // are already marked seen, so an error here would drop them from the retry.
                val page =
                    loadPage(requested, owner).getOrElse { error ->
                        if (results.isEmpty()) return@withContext LoadResult.Error(error)
                        emptyLoadsInARow = 0
                        return@withContext LoadResult.Page(data = results, prevKey = null, nextKey = requested)
                    }
                if (page.owner.id.isNotBlank()) owner = page.owner
                if ((params.key == null && requests == 0) || page.filters.isNotEmpty()) onPageLoaded(page)
                requests++

                results += seen.filter(page.items.membersOnlyFiltered().watchFiltered()) { it.pagingKey() }
                requested = page.continuation.takeUnless { it == requested }
            } while ((watchState != WatchState.ANY || hideMembersOnly) &&
                results.size < MIN_FILTERED_PAGE &&
                requested != null &&
                requests < MAX_REQUESTS_PER_LOAD
            )
            emptyLoadsInARow = if (results.isEmpty()) emptyLoadsInARow + 1 else 0
            LoadResult.Page(
                data = results,
                prevKey = null,
                nextKey = requested.takeUnless { emptyLoadsInARow >= MAX_EMPTY_LOADS },
            )
        }

    private fun List<FeedItem>.membersOnlyFiltered(): List<FeedItem> = if (hideMembersOnly) filterNot(FeedItem::isMembersOnly) else this

    private suspend fun List<FeedItem>.watchFiltered(): List<FeedItem> {
        if (watchState == WatchState.ANY) return this
        val watched = watchedVideos(mapNotNull { it.videoOrNull() })
        return filter { item -> item.keptBy(watchState) { video -> video.id in watched } }
    }

    private companion object {
        const val MIN_FILTERED_PAGE = 6
        const val MAX_REQUESTS_PER_LOAD = 3
        const val MAX_EMPTY_LOADS = 2
    }
}

/** One page of a feed tab: the first when [continuation] is null, otherwise the page it names. */
fun interface FeedTabPageLoader {
    suspend operator fun invoke(
        continuation: String?,
        owner: FeedItemOwner,
    ): Result<ChannelTabContent>
}

private fun FeedItem.pagingKey(): String =
    when (this) {
        is FeedItem.VideoItem -> video.id
        is FeedItem.ShortItem -> video.id
        is FeedItem.PlaylistItem -> playlist.id
        is FeedItem.RelatedChannelItem -> channel.id
        is FeedItem.PostItem -> post.id
    }
