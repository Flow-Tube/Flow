package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountFeedUnavailable
import io.github.aedev.flow.data.account.AccountFeeds
import io.github.aedev.flow.data.account.HomeSource
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.WebChip
import io.github.aedev.flow.innertube.pages.WebGridPage
import io.github.aedev.flow.innertube.pages.renderer.CommunityPost
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Home showing the signed-in account's feed instead of Flow's own, when the build offers one and the viewer chose it.
 * The account feed passes through the viewer's filters but is never ranked, merged or cached by Flow; any failure
 * hands Home back to Flow's own feed with one message. Once the feed runs out it carries on through its topic chips
 * in YouTube's order.
 */
internal class HomeAccountFeed(
    private val scope: CoroutineScope,
    private val session: HomeFeedSession,
    private val feeds: AccountFeeds?,
    private val source: Flow<HomeSource>,
) {
    private val uiState = session.uiState
    private var job: Job? = null
    private var moreJob: Job? = null
    private var continuation: String? = null
    private val chipsLeft = ArrayDeque<WebChip>()
    private val hasMore: Boolean get() = continuation != null || chipsLeft.isNotEmpty()

    /** On screen now: Flow's own loaders stay idle while this is true. */
    @Volatile
    var isActive = false
        private set

    val isLoading: Boolean get() = job?.isActive == true

    private val fallbackEvents = Channel<Int>(Channel.CONFLATED)

    /** The message for each time the account feed gave Home back to Flow's own. */
    val fallbacks: Flow<Int> = fallbackEvents.receiveAsFlow()

    val isOffered: Boolean get() = feeds != null

    /** Whether Home should load the account feed; false at once in builds without one. */
    suspend fun isChosen(): Boolean = feeds != null && source.first() == HomeSource.ACCOUNT

    /** Fires [onChange] when the viewer changes the source or the account changes, never for the first values. */
    fun watchChoice(onChange: () -> Unit) {
        val feeds = feeds ?: return
        scope.launch {
            combine(source, feeds.accountKey, ::Pair).distinctUntilChanged().drop(1).collect { onChange() }
        }
    }

    fun cancel() {
        job?.cancel()
        moreJob?.cancel()
        isActive = false
        uiState.update { it.copy(posts = emptyList()) }
    }

    /** Loads the first page; [fallBack] puts Flow's own feed back when it cannot. */
    fun load(fallBack: () -> Unit) {
        val feeds = feeds ?: return fallBack()
        moreJob?.cancel()
        job?.cancel()
        isActive = true
        continuation = null
        chipsLeft.clear()
        uiState.update { it.copy(isLoading = true, error = null, pendingFeed = null) }
        job =
            scope.launch(PerformanceDispatcher.networkIO) {
                val page = feeds.homePage(null)
                val error = page.exceptionOrNull()
                if (error is CancellationException) throw error
                val visible = page.getOrNull()?.let { visible(it) } ?: AccountFeedPage()
                val videos = visible.videos
                if (videos.isEmpty()) {
                    isActive = false
                    fallbackEvents.trySend((error as? AccountFeedUnavailable)?.messageRes ?: R.string.home_account_feed_unavailable)
                    scope.launch { fallBack() }
                    return@launch
                }
                continuation = page.getOrNull()?.continuation
                chipsLeft.addAll(page.getOrNull()?.chips.orEmpty())
                uiState.update {
                    it.copy(
                        videos = videos,
                        shorts = visible.shorts,
                        posts = visible.posts,
                        origins = emptyMap(),
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        loadMoreFailed = false,
                        hasMorePages = hasMore,
                        isFlowFeed = false,
                        error = null,
                        lastRefreshTime = System.currentTimeMillis(),
                    )
                }
            }
    }

    /**
     * Fetches the next page once the viewer nears the end of what is on screen: the feed's own, or once that ends the
     * next topic chip's. A page that brings nothing new is followed at once, a few at most, so the end never stalls.
     */
    fun onViewportChanged(lastVisibleVideoIndex: Int) {
        val state = uiState.value
        if (!hasMore || !isActive || state.isLoading || moreJob?.isActive == true) return
        if (!nearsEndOfFeed(lastVisibleVideoIndex, state.videos.size)) return
        uiState.update { it.copy(isLoadingMore = true, loadMoreFailed = false) }
        moreJob =
            scope.launch(PerformanceDispatcher.networkIO) {
                var quiet = 0
                while (quiet < MAX_QUIET_PAGES) {
                    val next = continuation ?: chipsLeft.removeFirstOrNull()?.token ?: break
                    val page = feeds?.homePage(next)?.getOrNull()
                    if (page == null) {
                        uiState.update { it.copy(isLoadingMore = false, loadMoreFailed = true) }
                        return@launch
                    }
                    continuation = page.continuation
                    if (append(visible(page)) > 0) break
                    quiet++
                }
                uiState.update { it.copy(isLoadingMore = false, hasMorePages = hasMore) }
            }
    }

    /** Adds what [more] holds that is not on screen yet, and says how many videos that was. */
    private fun append(more: AccountFeedPage): Int {
        var added = 0
        uiState.update { current ->
            val known = current.videos.mapTo(HashSet()) { it.id }
            val fresh = more.videos.filterNot { it.id in known }
            added = fresh.size
            current.copy(
                videos = current.videos + fresh,
                shorts = (current.shorts + more.shorts).distinctBy { it.id },
                posts = (current.posts + more.posts).distinctBy { it.id },
            )
        }
        return added
    }

    fun retryLoadMore() {
        uiState.update { it.copy(loadMoreFailed = false) }
        onViewportChanged(Int.MAX_VALUE)
    }

    private suspend fun visible(page: WebGridPage): AccountFeedPage {
        val exclusions = session.feedExclusions()
        val watched = session.watchedVideoIds.value

        fun List<Video>.kept() = filterNot { exclusions.hides(it) || exclusions.hidesAsAi(it) }.filterWatched(watched)
        val videos =
            page.items
                .filterIsInstance<FeedItem.VideoItem>()
                .map { it.video }
                .kept()
                .filterValid()
        val shorts =
            page.items
                .filterIsInstance<FeedItem.ShortItem>()
                .map { it.video }
                .kept()
        val posts =
            page.items
                .filterIsInstance<FeedItem.PostItem>()
                .map { it.post }
                .filterNot { post -> post.authorChannelId?.let(exclusions::hidesChannel) == true }
        return AccountFeedPage(videos, shorts, posts)
    }

    private companion object {
        const val MAX_QUIET_PAGES = 3
    }

    private data class AccountFeedPage(
        val videos: List<Video> = emptyList(),
        val shorts: List<Video> = emptyList(),
        val posts: List<CommunityPost> = emptyList(),
    )
}
