package io.github.aedev.flow.ui.screens.shorts

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.comments.CommentsPager
import io.github.aedev.flow.data.comments.VideoCommentsSource
import io.github.aedev.flow.data.engagement.FeedInvalidationBus
import io.github.aedev.flow.data.engagement.FeedbackUndo
import io.github.aedev.flow.data.engagement.VideoEngagementUseCase
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.feed.FeedPrefetchQueue
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.SavedShorts
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.model.toVideo
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.InteractionType
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.shorts.ShortAudioTrack
import io.github.aedev.flow.data.shorts.ShortPlaybackStreams
import io.github.aedev.flow.data.shorts.ShortVideoQuality
import io.github.aedev.flow.data.shorts.ShortsCommentsSource
import io.github.aedev.flow.data.shorts.ShortsFeedRepository
import io.github.aedev.flow.data.shorts.ShortsMetadataRepository
import io.github.aedev.flow.data.shorts.ShortsStreamResolver
import io.github.aedev.flow.data.shorts.ShortsWatchHistory
import io.github.aedev.flow.data.shorts.log.ShortsReelEvent
import io.github.aedev.flow.data.shorts.log.ShortsReelLog
import io.github.aedev.flow.data.shorts.log.ShortsReelView
import io.github.aedev.flow.data.shorts.queue.ShortsQueueChange
import io.github.aedev.flow.data.shorts.queue.ShortsQueueController
import io.github.aedev.flow.data.shorts.queue.ShortsQueueLoaderFactory
import io.github.aedev.flow.data.shorts.queue.ShortsQueueSource
import io.github.aedev.flow.data.shorts.queue.openAtVideoId
import io.github.aedev.flow.data.stats.VideoStatsRecorder
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.innertube.pages.VideoCommentSort
import io.github.aedev.flow.innertube.pages.VideoDescriptionPage
import io.github.aedev.flow.player.stream.StreamSizeEstimator
import io.github.aedev.flow.utils.LoadErrorKind
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

@HiltViewModel
class ShortsViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: YouTubeRepository,
        private val feed: ShortsFeedRepository,
        private val streams: ShortsStreamResolver,
        private val metadata: ShortsMetadataRepository,
        private val engagement: VideoEngagementUseCase,
        savedShorts: SavedShorts,
        private val watchHistory: ShortsWatchHistory,
        private val queueFactory: ShortsQueueLoaderFactory,
        private val playerPreferences: PlayerPreferences,
        private val videoStats: VideoStatsRecorder,
        private val feedback: VideoFeedbackUseCase,
        private val reelLog: ShortsReelLog,
        accountActions: Optional<AccountActions> = Optional.empty(),
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(ShortsUiState())
        val uiState: StateFlow<ShortsUiState> = _uiState.asStateFlow()

        private var queue: ShortsQueueController? = null
        private var loadedSource: ShortsQueueSource? = null
        private var loadJob: Job? = null

        private val prefetch =
            FeedPrefetchQueue(
                prefetchAheadItemCount = PREFETCH_AHEAD_REELS,
                triggerRemainingItems = PREFETCH_TRIGGER_REMAINING,
            )

        private val comments =
            CommentsPager(
                source = ShortsCommentsSource(metadata, fallback = VideoCommentsSource(repository)),
                scope = viewModelScope,
                fetchTimeoutMs = COMMENTS_FETCH_TIMEOUT_MS,
            )

        val commentsState: StateFlow<List<Comment>> = comments.comments
        val isLoadingComments: StateFlow<Boolean> = comments.isLoading
        val commentSortOptions: StateFlow<List<VideoCommentSort>> = comments.sortOptions
        val isLoadingMoreComments: StateFlow<Boolean> = comments.isLoadingMore
        val hasMoreComments: StateFlow<Boolean> = comments.hasMore
        val commentTotalText: StateFlow<String?> = comments.totalText
        val commentsDisabled: StateFlow<Boolean> = comments.isDisabled

        val oldestCommentsCapped: StateFlow<Boolean> = comments.oldestCapped

        private val enricher =
            ShortsReelEnricher(
                scope = viewModelScope,
                repository = repository,
                feed = feed,
                metadata = metadata,
                playerPreferences = playerPreferences,
                shorts = { _uiState.value.shorts },
                queue = { queue },
                publishQueue = ::publishQueue,
            )

        private val watchSignals = ShortsWatchSignals(viewModelScope, watchHistory, videoStats, accountActions.orElse(null))

        private val engagementState = ShortsEngagementState(viewModelScope, engagement, savedShorts, reelLog::acted)

        private val _restoredPage = MutableSharedFlow<Int>(extraBufferCapacity = 1)

        /** The page a short an Undo put back sits on; the pager keeps the short it shows, so it has to be moved there. */
        val restoredPage: SharedFlow<Int> = _restoredPage.asSharedFlow()

        private val _snackbarMessage = MutableStateFlow<ShortsMessage?>(null)
        val snackbarMessage: StateFlow<ShortsMessage?> = _snackbarMessage.asStateFlow()

        fun clearSnackbar() {
            _snackbarMessage.value = null
        }

        init {
            engagementState.collectSavedShorts()
            viewModelScope.launch {
                FeedInvalidationBus.events.collect { event ->
                    if (event is FeedInvalidationBus.Event.ChannelBlocked) dropChannel(event.channelId)
                }
            }
        }

        /** Mirrors the controller's state into [uiState], the single thing the screen observes. */
        private fun publishQueue() {
            val controller = queue ?: return
            _uiState.value =
                _uiState.value.copy(
                    shorts = controller.items.value,
                    currentIndex = controller.currentIndex.value,
                    isLoadingMore = controller.isLoadingMore.value,
                )
        }

        fun isVideoLikedState(videoId: String): StateFlow<Boolean> = engagementState.isLiked(videoId)

        fun isChannelSubscribedState(channelId: String): StateFlow<Boolean> = engagementState.isSubscribed(channelId)

        fun isShortSavedState(videoId: String): StateFlow<Boolean> = engagementState.isSaved(videoId)

        /**
         * Opens the queue for [source]. Every surface funnels through here; which loader that needs,
         * and whether the algorithmic feed follows it, is [ShortsQueueLoaderFactory]'s decision.
         *
         * Idempotent for the same source: re-entering the screen must not refetch or reset the
         * position. A different source rebuilds, because a reused back stack entry hands this
         * ViewModel a new source rather than a new ViewModel.
         */
        fun load(source: ShortsQueueSource) {
            if (source == loadedSource && (queue != null || _uiState.value.isLoading)) return
            loadJob?.cancel()
            loadedSource = source

            val resolved = queueFactory.resolve(source)
            val controller = queueFactory.create(resolved)
            queue = controller
            _uiState.value = ShortsUiState(isLoading = true)

            // Resolving the tapped short's streams starts now rather than after the queue loads, so
            // playback is not gated on whichever network call the source happens to need.
            resolved.openAtVideoId?.let { prefetchPlaybackStreams(listOf(it)) }
            val openedEarly = controller.openOnStartEarly(resolved.openAtVideoId)
            if (openedEarly) publishQueue()

            loadJob =
                viewModelScope.launch(PerformanceDispatcher.networkIO) {
                    try {
                        controller.loadInitial(resolved.openAtVideoId)
                        _uiState.value = _uiState.value.copy(isLoading = false)
                        publishQueue()

                        val items = controller.items.value
                        val at = controller.currentIndex.value
                        prefetchPlaybackStreams(listOfNotNull(items.getOrNull(at)?.id, items.getOrNull(at + 1)?.id))
                        onScreenVisible()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "Error loading shorts queue", e)
                        if (openedEarly) {
                            // The opened short is already playing; paging retries the feed later.
                            _uiState.value = _uiState.value.copy(isLoading = false)
                            return@launch
                        }
                        queue = null
                        _uiState.value =
                            _uiState.value.copy(
                                isLoading = false,
                                error = context.getString(LoadErrorKind.of(e).messageRes(R.string.error_failed_to_load_shorts)),
                            )
                    }
                }
        }

        fun retry(source: ShortsQueueSource) {
            queue = null
            loadedSource = null
            _uiState.value = _uiState.value.copy(error = null)
            load(source)
        }

        fun loadMoreShorts() {
            val controller = queue ?: return
            // A short opened early is on screen while the first page loads; paging waits for that page.
            if (_uiState.value.isLoading || !controller.hasMore || controller.isLoadingMore.value) return

            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                _uiState.value = _uiState.value.copy(isLoadingMore = true)
                val before = controller.items.value.size
                try {
                    controller.loadMore()
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading more shorts", e)
                } finally {
                    _uiState.value = _uiState.value.copy(isLoadingMore = false)
                    publishQueue()
                }
                val after = controller.items.value.size
                if (after > before && prefetch.currentRequest(after) != null) loadMoreShorts()
            }
        }

        private fun prefetchPlaybackStreams(videoIds: List<String>) {
            if (videoIds.isEmpty()) return
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val targetHeight =
                    shortsTargetHeight(
                        isWifi = isOnWifi(context),
                        wifiQuality = playerPreferences.shortsQualityWifi.first(),
                        cellularQuality = playerPreferences.shortsQualityCellular.first(),
                    )
                val preferredLang = playerPreferences.preferredAudioLanguage.first()
                videoIds.forEach { id ->
                    launch { runCatching { getPlaybackStreams(id, targetHeight, preferredLang) } }
                }
            }
        }

        /**
         * The pager's single report of where the user is. Also the only place that decides to page
         * ahead.
         */
        fun updateCurrentIndex(index: Int) {
            val controller = queue ?: return
            controller.setCurrentIndex(index)
            _uiState.value = _uiState.value.copy(currentIndex = controller.currentIndex.value)

            prefetch
                .onViewportChanged(currentItemCount = controller.items.value.size, lastVisibleItemIndex = index)
                ?.let { loadMoreShorts() }
        }

        /** A reel counts as seen once it has actually been on screen for a moment, never when fetched. */
        fun onReelShown(videoId: String) {
            viewModelScope.launch(PerformanceDispatcher.diskIO) { feed.recordShown(videoId) }
        }

        /**
         * Streams for [videoId]; the `/player` response that carries them also names the reel, so
         * the queue learns its title, channel and view count from the same request.
         */
        suspend fun getPlaybackStreams(
            videoId: String,
            targetHeight: Int,
            preferredAudioLanguage: String,
        ): ShortPlaybackStreams? {
            val resolved = streams.resolve(videoId, targetHeight, preferredAudioLanguage) ?: return null
            resolved.details?.let { enricher.applyDetails(videoId, it) }
            return resolved
        }

        fun forgetStreams(videoId: String) = streams.forget(videoId)

        fun isReelRefused(videoId: String): Boolean = streams.isRefused(videoId)

        suspend fun availableQualities(videoId: String): List<ShortVideoQuality> = streams.availableQualities(videoId)

        suspend fun availableAudioTracks(videoId: String): List<ShortAudioTrack> = streams.availableAudioTracks(videoId)

        suspend fun downloadFormats(
            videoId: String,
        ): Pair<List<PlayerResponse.StreamingData.Format>, List<PlayerResponse.StreamingData.Format>> = streams.downloadFormats(videoId)

        /** Total download size per `(resolution, codec)` pair. Pure: nothing here goes to the network. */
        suspend fun streamSizesFor(
            videoId: String,
            videoFormats: List<PlayerResponse.StreamingData.Format>,
            audioFormats: List<PlayerResponse.StreamingData.Format>,
        ): Map<String, Long> = StreamSizeEstimator.fromInnerTubeFormats(videoFormats, audioFormats, streams.durationMs(videoId) ?: 0L)

        fun loadShortDetails(videoId: String) = enricher.loadDetails(videoId)

        fun loadShortDescription(videoId: String) = enricher.loadDescription(videoId)

        val shortDescriptionPages: StateFlow<Map<String, VideoDescriptionPage>> = enricher.descriptionPages

        suspend fun toggleLike(short: ShortVideo) = engagementState.toggleLike(short)

        suspend fun toggleSubscription(
            channelId: String,
            channelName: String,
            channelThumbnail: String,
        ) = engagementState.toggleSubscription(channelId, channelName, channelThumbnail)

        fun toggleSaveShort(short: ShortVideo) = engagementState.toggleSave(short)

        fun recordShortProgress(
            short: ShortVideo,
            positionMs: Long,
            durationMs: Long,
        ) = watchSignals.recordProgress(short, positionMs, durationMs)

        fun recordShortAbandoned(
            short: ShortVideo,
            positionMs: Long,
            durationMs: Long,
        ) = watchSignals.recordAbandoned(short, positionMs, durationMs)

        fun recordShortWatched(
            short: ShortVideo,
            positionMs: Long,
            durationMs: Long,
        ) = watchSignals.recordWatched(short, positionMs, durationMs)

        internal fun onReelLeft(
            short: ShortVideo,
            view: ShortsReelView,
        ) {
            reelLog.viewed(short, view)
            val refused = feed.noteLeft(short.id, view.skipped)
            if (refused.isNotEmpty() && queue?.dropAhead(refused) == ShortsQueueChange.ListOnly) publishQueue()
        }

        fun loadComments(videoId: String) = comments.load(videoId)

        fun selectCommentSort(
            videoId: String,
            sort: VideoCommentSort,
        ) = comments.selectSort(videoId, sort)

        fun selectOldestComments(
            videoId: String,
            newest: VideoCommentSort,
        ) = comments.selectOldest(videoId, newest)

        fun selectTimedComments(
            videoId: String,
            orders: List<VideoCommentSort>,
        ) = comments.selectTimed(videoId, orders)

        fun loadMoreComments(videoId: String) = comments.loadMore(videoId)

        fun loadCommentReplies(
            videoId: String,
            comment: Comment,
        ) = comments.loadReplies(videoId, comment)

        fun loadMoreCommentReplies(
            videoId: String,
            comment: Comment,
        ) = comments.loadMoreReplies(videoId, comment)

        /** Opens a related chain from [short] and interleaves its first page right after the current reel. */
        fun wantMoreLikeThis(short: ShortVideo) {
            reelLog.acted(short, ShortsReelEvent.WANT_MORE)
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    FlowNeuroEngine.onVideoInteraction(short.toVideo(), InteractionType.LIKED)
                    val page = feed.chainFrom(short)
                    if (queue?.mergeDiscovery(page) != ShortsQueueChange.None) publishQueue()
                    _snackbarMessage.value = ShortsMessage(context.getString(R.string.shorts_showing_more_like_this))
                } catch (e: Exception) {
                    Log.e(TAG, "Error signaling want more", e)
                }
            }
        }

        /** A reel the user stayed on becomes a weak seed for the chains that follow this session. */
        fun onReelDwelled(short: ShortVideo) = feed.noteDwell(short)

        fun onScreenVisible() {
            prefetch
                .onVisible(currentItemCount = queue?.items?.value?.size ?: 0, feedReady = queue != null)
                ?.let { loadMoreShorts() }
        }

        fun onScreenHidden() = prefetch.onHidden()

        /** "Don't show this channel": the same permanent block the Home feed's sheet applies. */
        fun blockChannel(short: ShortVideo) {
            reelLog.acted(short, ShortsReelEvent.CHANNEL_BLOCKED)
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    val index = queue?.items?.value?.indexOfFirst { it.id == short.id } ?: -1
                    val blocked = feedback.blockChannel(short.toVideo())
                    dropChannel(blocked.channelId)
                    _snackbarMessage.value =
                        ShortsMessage(context.getString(R.string.channel_blocked_toast, blocked.channelName)) {
                            undoBlockChannel(short, index, blocked.channelId)
                        }
                } catch (e: Exception) {
                    Log.e(TAG, "Error blocking channel", e)
                    _snackbarMessage.value = ShortsMessage(context.getString(R.string.quick_actions_error_template, e.message))
                }
            }
        }

        private fun undoBlockChannel(
            short: ShortVideo,
            index: Int,
            channelId: String,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    feedback.unblockChannel(channelId)
                    restoreAt(short, index)
                } catch (e: Exception) {
                    Log.e(TAG, "Error undoing the channel block", e)
                }
            }
        }

        private fun restoreAt(
            short: ShortVideo,
            index: Int,
        ) {
            val change = if (index >= 0) queue?.restore(short, index) else null
            if (change != null && change != ShortsQueueChange.None) publishQueue()
            if (change == ShortsQueueChange.CurrentItemChanged) _restoredPage.tryEmit(index)
        }

        private fun dropChannel(channelId: String) {
            feed.evictChannel(channelId)
            if (queue?.removeChannel(channelId) != ShortsQueueChange.None) publishQueue()
        }

        fun notInterested(short: ShortVideo) {
            reelLog.acted(short, ShortsReelEvent.NOT_INTERESTED)
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    val index = queue?.items?.value?.indexOfFirst { it.id == short.id } ?: -1
                    val undo = feedback.markNotInterested(short.toVideo())

                    queue?.remove(short.id)
                    publishQueue()

                    _snackbarMessage.value =
                        ShortsMessage(context.getString(R.string.shorts_showing_less_like_this)) { undoNotInterested(short, index, undo) }
                } catch (e: Exception) {
                    Log.e(TAG, "Error marking not interested", e)
                }
            }
        }

        private fun undoNotInterested(
            short: ShortVideo,
            index: Int,
            undo: FeedbackUndo,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    feedback.undo(undo)
                    restoreAt(short, index)
                } catch (e: Exception) {
                    Log.e(TAG, "Error undoing not interested", e)
                }
            }
        }

        companion object {
            private const val TAG = "ShortsViewModel"

            /** Reels kept loaded past the one on screen, and how few remaining arm the next page. */
            private const val PREFETCH_AHEAD_REELS = 12
            private const val PREFETCH_TRIGGER_REMAINING = 6

            private const val COMMENTS_FETCH_TIMEOUT_MS = 10_000L
        }
    }

/** A confirmation for the Shorts snackbar, with an Undo when the action can be taken back. */
class ShortsMessage(
    val text: String,
    val undo: (() -> Unit)? = null,
)
