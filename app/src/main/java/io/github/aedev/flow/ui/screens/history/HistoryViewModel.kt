package io.github.aedev.flow.ui.screens.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.engagement.HiddenContent
import io.github.aedev.flow.data.engagement.HiddenContentStore
import io.github.aedev.flow.data.local.HistoryCursor
import io.github.aedev.flow.data.local.HistoryListQuery
import io.github.aedev.flow.data.local.HistoryPagingSource
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.local.dao.VideoDao
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.local.entity.VideoEntity
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.local.historyPageReader
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.PlaylistRepository
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.shorts.ShortsContentFilter
import io.github.aedev.flow.data.shorts.queue.ShortsQueueHandoff
import io.github.aedev.flow.data.shorts.queue.ShortsQueueSource
import io.github.aedev.flow.data.video.RecentVideoQueues
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

private const val ENRICHMENT_BATCH_LIMIT = 30
private const val ENRICHMENT_CHUNK_SIZE = 5
private const val ENRICHMENT_CHUNK_DELAY_MS = 300L
private const val HISTORY_LIST_PAGE_SIZE = 50

enum class HistoryContentFilter {
    All,

    /** The videos Continue watching would list, all of them rather than the shelf's newest (#2844). */
    Unfinished,
    Videos,
    Shorts,
    Music,
    LocalVideos,
    LocalMusic,
}

enum class HistorySort {
    Newest,
    Oldest,
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HistoryViewModel
    @Inject
    constructor(
        private val viewHistory: ViewHistory,
        private val youTubeRepository: YouTubeRepository,
        private val videoDao: VideoDao,
        private val watchHistoryDao: WatchHistoryDao,
        private val shortsContentFilter: ShortsContentFilter,
        private val shortsQueueHandoff: ShortsQueueHandoff,
        private val musicPlaylists: PlaylistRepository,
        private val recentQueues: RecentVideoQueues,
        hiddenContent: HiddenContentStore,
        playerPreferences: PlayerPreferences,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val isEnriching = AtomicBoolean(false)
        private val attemptedEnrichment: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val sharing = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L)

        private val _uiState = MutableStateFlow(HistoryUiState())
        val uiState: StateFlow<HistoryUiState> = _uiState.asStateFlow()

        private val _searchQuery = MutableStateFlow("")
        val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

        private val _contentFilter =
            MutableStateFlow(historyFilterFromRoute(savedStateHandle.get<String>(HISTORY_FILTER_ARG)))
        val contentFilter: StateFlow<HistoryContentFilter> = _contentFilter.asStateFlow()

        private val _sortOrder = MutableStateFlow(HistorySort.Newest)
        val sortOrder: StateFlow<HistorySort> = _sortOrder.asStateFlow()

        private val _yearFilter = MutableStateFlow<Int?>(null)
        val yearFilter: StateFlow<Int?> = _yearFilter.asStateFlow()

        val availableYears: StateFlow<List<Int>> =
            watchHistoryDao.observeHistoryYears().stateIn(viewModelScope, sharing, emptyList())

        /** Whether any history row exists at all, to tell an empty history from a search with no match. */
        val hasHistory: StateFlow<Boolean> =
            watchHistoryDao
                .getCount()
                .map { it > 0 }
                .distinctUntilChanged()
                .stateIn(viewModelScope, sharing, false)

        val hasShorts: StateFlow<Boolean> = watchHistoryDao.observeHasShorts().stateIn(viewModelScope, sharing, false)

        private val watchedRule =
            combine(playerPreferences.hideWatchedVideosFromHome, playerPreferences.watchedThreshold, ::Pair)

        private val listQuery =
            combine(_searchQuery, _contentFilter, _sortOrder, _yearFilter, shortsContentFilter.enabled.combine(watchedRule, ::Pair)) {
                query,
                filter,
                sort,
                year,
                (shortsEnabled, watched),
                ->
                historyListQuery(filter, shortsEnabled, year, query, sort, hideWatched = watched.first, watchedThreshold = watched.second)
            }.distinctUntilChanged()

        val history: Flow<PagingData<HistoryRow>> =
            listQuery
                .flatMapLatest { query ->
                    Pager(PagingConfig(pageSize = HISTORY_LIST_PAGE_SIZE, enablePlaceholders = false)) {
                        historySource(query)
                    }.flow
                }.cachedIn(viewModelScope)
                .combine(hiddenContent.hidden) { rows, hidden ->
                    if (hidden.isEmpty) rows else rows.filter { !it.isHiddenBy(hidden) }
                }

        init {
            viewModelScope.launch {
                shortsContentFilter.enabled.collect { enabled ->
                    _uiState.update { it.copy(shortsEnabled = enabled) }
                    if (!enabled && _contentFilter.value == HistoryContentFilter.Shorts) {
                        _contentFilter.value = HistoryContentFilter.All
                    }
                }
            }
        }

        private fun historySource(query: HistoryListQuery): HistoryPagingSource<HistoryRow> {
            val source =
                HistoryPagingSource(
                    oldestFirst = query.oldestFirst,
                    reader = watchHistoryDao.historyPageReader(query),
                    cursorOf = { HistoryCursor(it.entry.timestamp, it.entry.videoId) },
                    present = ::presentPage,
                )
            val watcher =
                viewModelScope.launch {
                    viewHistory.invalidations().drop(1).first()
                    source.invalidate()
                }
            source.registerInvalidatedCallback { watcher.cancel() }
            return source
        }

        private suspend fun presentPage(rows: List<WatchHistoryEntity>): List<HistoryRow> {
            val enriched = enrichFromDatabase(rows.map { it.toDomain() })
            val shortVideos = loadShortVideos(enriched)
            val stubs =
                enriched.filter { entry ->
                    !entry.isLocal &&
                        entry.videoId !in attemptedEnrichment &&
                        (
                            entry.title.isEmpty() ||
                                entry.channelName.isEmpty() ||
                                (entry.isShort && !shortVideos.containsKey(entry.videoId))
                        )
                }
            if (stubs.isNotEmpty()) enrichFromApi(stubs.take(ENRICHMENT_BATCH_LIMIT))
            return enriched.map { HistoryRow(entry = it, shortVideo = shortVideos[it.videoId]) }
        }

        fun setSearchQuery(query: String) {
            _searchQuery.value = query
        }

        fun setContentFilter(filter: HistoryContentFilter) {
            _contentFilter.value = filter
        }

        fun setSortOrder(sort: HistorySort) {
            _sortOrder.value = sort
        }

        fun setYearFilter(year: Int?) {
            _yearFilter.value = year
        }

        fun shortsRowSource(
            row: List<Video>,
            tapped: Video,
        ): ShortsQueueSource = shortsQueueHandoff.sourceForShelf(row, tapped)

        private suspend fun enrichFromDatabase(history: List<VideoHistoryEntry>): List<VideoHistoryEntry> {
            val lookupIds =
                history
                    .filter { it.title.isEmpty() || it.channelName.isEmpty() || it.isShort }
                    .map { it.videoId }
                    .distinct()
            val cached =
                if (lookupIds.isEmpty()) {
                    emptyMap()
                } else {
                    videoDao.getVideosByIds(lookupIds).associateBy { it.id }
                }

            return history.map { entry ->
                var enriched = entry
                val dbVideo = cached[entry.videoId]

                if (enriched.thumbnailUrl.isEmpty()) {
                    enriched =
                        enriched.copy(
                            thumbnailUrl =
                                ThumbnailUrlResolver.normalizeVideoThumbnail(
                                    enriched.videoId,
                                    dbVideo?.thumbnailUrl,
                                ),
                        )
                }

                if (dbVideo != null) {
                    if (enriched.title.isEmpty() && dbVideo.title.isNotEmpty()) {
                        enriched = enriched.copy(title = dbVideo.title)
                    }
                    if (enriched.channelName.isEmpty() && dbVideo.channelName.isNotEmpty()) {
                        enriched = enriched.copy(channelName = dbVideo.channelName, channelId = dbVideo.channelId)
                    }
                    if (dbVideo.thumbnailUrl.isNotEmpty() &&
                        ThumbnailUrlResolver.isYoutubeVideoThumbnail(enriched.thumbnailUrl)
                    ) {
                        enriched = enriched.copy(thumbnailUrl = dbVideo.thumbnailUrl)
                    }
                }
                enriched
            }
        }

        private suspend fun loadShortVideos(entries: List<VideoHistoryEntry>): Map<String, Video> {
            val shorts = entries.filter { it.isShort }
            if (shorts.isEmpty()) return emptyMap()
            val cached = videoDao.getVideosByIds(shorts.map { it.videoId }.distinct()).associateBy { it.id }
            return shorts
                .mapNotNull { entry ->
                    cached[entry.videoId]
                        ?.toDomain()
                        ?.copy(
                            isShort = true,
                            isMusic = entry.isMusic,
                            timestamp = entry.timestamp,
                        )?.let { entry.videoId to it }
                }.toMap()
        }

        private fun enrichFromApi(stubs: List<VideoHistoryEntry>) {
            if (!isEnriching.compareAndSet(false, true)) return
            attemptedEnrichment.addAll(stubs.map { it.videoId })
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                try {
                    stubs.chunked(ENRICHMENT_CHUNK_SIZE).forEach { chunk ->
                        chunk.forEach { stub ->
                            try {
                                val video = youTubeRepository.getVideo(stub.videoId) ?: return@forEach
                                val entity = VideoEntity.fromDomain(video)
                                videoDao.insertVideoOrIgnore(entity)
                                videoDao.updateVideoMetadata(
                                    id = entity.id,
                                    title = entity.title,
                                    channelName = entity.channelName,
                                    channelId = entity.channelId,
                                    thumbnailUrl = entity.thumbnailUrl,
                                    duration = entity.duration,
                                    viewCount = entity.viewCount,
                                    uploadDate = entity.uploadDate,
                                    timestamp = entity.timestamp,
                                    description = entity.description,
                                    channelThumbnailUrl = entity.channelThumbnailUrl,
                                )
                                watchHistoryDao.upsert(
                                    WatchHistoryEntity(
                                        videoId = stub.videoId,
                                        position = stub.position,
                                        duration = video.duration * 1000L,
                                        timestamp = stub.timestamp,
                                        title = video.title,
                                        thumbnailUrl =
                                            ThumbnailUrlResolver.normalizeVideoThumbnail(
                                                stub.videoId,
                                                video.thumbnailUrl,
                                            ),
                                        channelName = video.channelName,
                                        channelId = video.channelId,
                                        isMusic = stub.isMusic,
                                        isShort = stub.isShort || video.isShort,
                                    ),
                                )
                            } catch (_: Exception) {
                            }
                        }
                        delay(ENRICHMENT_CHUNK_DELAY_MS)
                    }
                } finally {
                    isEnriching.set(false)
                }
            }
        }

        fun clearHistory() {
            viewModelScope.launch {
                viewHistory.clearAllHistory()
                musicPlaylists.clearHistory()
                recentQueues.clear()
            }
        }

        fun clearShortsHistory() {
            viewModelScope.launch {
                viewHistory.clearShortsHistory()
            }
        }

        fun removeFromHistory(videoId: String) {
            viewModelScope.launch {
                viewHistory.clearVideoHistory(videoId)
                musicPlaylists.removeFromHistory(videoId)
            }
        }

        fun restoreHistoryEntry(entry: VideoHistoryEntry) {
            viewModelScope.launch {
                viewHistory.bulkSaveHistoryEntries(listOf(entry))
            }
        }
    }

data class HistoryUiState(
    val shortsEnabled: Boolean = true,
)

/** One row of the History list, with the cached Short behind [entry] when there is one. */
data class HistoryRow(
    val entry: VideoHistoryEntry,
    val shortVideo: Video?,
)

/** Whether the viewer marked this "Not interested" or blocked its channel since the screen loaded it. */
internal fun HistoryRow.isHiddenBy(hidden: HiddenContent): Boolean = hidden.hides(entry.videoId, entry.channelId)
