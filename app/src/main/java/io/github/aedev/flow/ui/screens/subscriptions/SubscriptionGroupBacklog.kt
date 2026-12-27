package io.github.aedev.flow.ui.screens.subscriptions

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.filter
import androidx.paging.map
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.subscriptions.BacklogChannel
import io.github.aedev.flow.data.subscriptions.ChannelUploadsClient
import io.github.aedev.flow.data.subscriptions.GroupBacklog
import io.github.aedev.flow.data.subscriptions.GroupBacklogPagingSource
import io.github.aedev.flow.data.subscriptions.SubscriptionRefreshPlanner
import io.github.aedev.flow.data.subscriptions.withHighQualityThumbnails
import io.github.aedev.flow.data.subscriptions.withRelativeUploadDates
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private const val BACKLOG_PAGE_SIZE = 20

/** The group the older uploads were asked for, and where each of its channels starts. */
private data class BacklogRequest(
    val group: String,
    val start: GroupBacklog,
    val owners: Map<String, FeedItemOwner>,
)

/**
 * A selected group's uploads past what the feed stores, loaded as the list scrolls past its end
 * (#2748). Only a group of up to [SubscriptionRefreshPlanner.DEEP_READ_MAX_CHANNELS] channels gets
 * them; All and Ungrouped keep the feed's window. Nothing loads until [reachedEnd], and a group
 * change or a pull-to-refresh drops what was loaded.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SubscriptionGroupBacklog(
    scope: CoroutineScope,
    private val uploads: ChannelUploadsClient,
    private val feed: SubscriptionFeedPresenter,
    private val uiState: StateFlow<SubscriptionsUiState>,
) {
    private val request = MutableStateFlow<BacklogRequest?>(null)

    private val filterInputs =
        uiState
            .map { listOf(it.showSubscriptionVideos, it.showSubscriptionLive, it.showSubscriptionUpcoming) }
            .distinctUntilChanged()

    val videos: Flow<PagingData<Video>> =
        request
            .flatMapLatest { request ->
                if (request == null) {
                    flowOf(PagingData.empty())
                } else {
                    Pager(PagingConfig(pageSize = BACKLOG_PAGE_SIZE, initialLoadSize = BACKLOG_PAGE_SIZE, enablePlaceholders = false)) {
                        GroupBacklogPagingSource(request.start) { channelId, continuation ->
                            uploads.videosPage(request.owners.getValue(channelId), continuation)
                        }
                    }.flow
                }
            }.cachedIn(scope)
            .combine(filterInputs) { videos, _ ->
                val filters = feed.currentFilters()
                val channels = uiState.value.subscribedChannels
                val now = System.currentTimeMillis()
                videos
                    .filter { filters.admits(it) && !it.isShort && it.id !in filters.watchedVideoIds }
                    .map {
                        listOf(it)
                            .withHighQualityThumbnails()
                            .withSubscriptionAvatars(channels)
                            .withRelativeUploadDates(now)
                            .single()
                    }
            }

    /** Whether the selected chip is a group the backlog serves. */
    fun servesSelection(state: SubscriptionsUiState): Boolean = backlogGroup(state) != null

    /** The list reached the end of the feed's rows: starts the selected group's older uploads, once. */
    fun reachedEnd() {
        val state = uiState.value
        val group = backlogGroup(state) ?: return
        if (request.value?.group == group) return
        val channelIds = state.selectedGroupScope().orEmpty()
        val stored = feed.latestFeedVideos
        val floors = stored.filter { it.channelId in channelIds && it.timestamp > 0L }.groupBy { it.channelId }
        val channelsById = state.subscribedChannels.associateBy { it.id }
        request.value =
            BacklogRequest(
                group = group,
                start =
                    GroupBacklog(
                        channels =
                            channelIds.map { id ->
                                BacklogChannel(id, floor = floors[id]?.minOf { it.timestamp } ?: Long.MAX_VALUE)
                            },
                        knownIds = stored.mapTo(HashSet()) { it.id },
                    ),
                owners =
                    channelIds.associateWith { id ->
                        val channel = channelsById[id]
                        FeedItemOwner(id = id, name = channel?.name.orEmpty(), avatarUrl = channel?.thumbnailUrl.orEmpty())
                    },
            )
    }

    fun reset() {
        request.value = null
    }

    private fun backlogGroup(state: SubscriptionsUiState): String? {
        val chip = state.selectedChip() ?: return null
        if (chip == UNGROUPED_GROUP_KEY) return null
        val size = state.selectedGroupScope()?.size ?: return null
        return chip.takeIf { size in 1..SubscriptionRefreshPlanner.DEEP_READ_MAX_CHANNELS }
    }
}
