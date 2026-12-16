package io.github.aedev.flow.ui.screens.subscriptions

import io.github.aedev.flow.data.model.Channel
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FeedExclusions
import io.github.aedev.flow.data.subscriptions.LookedUpRows
import io.github.aedev.flow.data.subscriptions.channelsWithNewUploads
import io.github.aedev.flow.data.subscriptions.withHighQualityThumbnails
import io.github.aedev.flow.data.subscriptions.withPlayerMetadata
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel.Factory.CONFLATED
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel as RenderRequests

/**
 * Turns the stored or refreshing feed into the screen's sections. Renders run one at a time from the newest inputs,
 * so an older list can never land after a newer one, and lengths the player lookups found are kept on every list a
 * refresh hands over, including rows it has not stored yet (#2573).
 */
internal class SubscriptionFeedPresenter(
    scope: CoroutineScope,
    private val uiState: MutableStateFlow<SubscriptionsUiState>,
    private val exclusions: suspend () -> FeedExclusions,
) {
    @Volatile var latestFeedVideos: List<Video> = emptyList()
        private set

    @Volatile var watchedVideoIds: Set<String> = emptySet()

    @Volatile var watchedShortIds: Set<String> = emptySet()

    @Volatile var unplayableVideoIds: Set<String> = emptySet()

    @Volatile var excludedShortsChannelIds: Set<String> = emptySet()

    @Volatile var startedVideoIds: Set<String> = emptySet()

    @Volatile var channelSeenAt: Map<String, Long> = emptyMap()

    @Volatile var newVideosSince = 0L

    @Volatile private var channels: List<Channel>? = null

    @Volatile private var held: List<Video>? = null

    private val lookedUp = LookedUpRows()
    private val requests = RenderRequests<Unit>(CONFLATED)

    init {
        scope.launch(PerformanceDispatcher.diskIO) {
            for (request in requests) render()
        }
    }

    /** With [holdNew], uploads the screen does not have yet wait for [showHeld] (#2574). */
    @Synchronized
    fun show(
        videos: List<Video>,
        holdNew: Boolean = false,
    ) {
        val filled = lookedUp.fillMissing(videos)
        if (holdNew) {
            val arrivals = holdNewArrivals(latestFeedVideos, filled)
            latestFeedVideos = arrivals.shown
            held = arrivals.held
        } else {
            latestFeedVideos = filled
            held = null
        }
        requests.trySend(Unit)
    }

    /** Shows the held uploads; false when nothing was held. */
    @Synchronized
    fun showHeld(): Boolean {
        val videos = held ?: return false
        held = null
        latestFeedVideos = videos
        requests.trySend(Unit)
        return true
    }

    fun showChannels(channels: List<Channel>) {
        this.channels = channels
        requests.trySend(Unit)
    }

    fun refresh() {
        if (latestFeedVideos.isNotEmpty()) requests.trySend(Unit)
    }

    @Synchronized
    fun applyLookups(enrichedById: Map<String, Video>) {
        lookedUp.remember(enrichedById.values)
        latestFeedVideos = latestFeedVideos.map { video -> enrichedById[video.id]?.let(video::withPlayerMetadata) ?: video }
        held = held?.map { video -> enrichedById[video.id]?.let(video::withPlayerMetadata) ?: video }
        requests.trySend(Unit)
    }

    /** The switches, hides and blocks the screen applies right now. */
    suspend fun currentFilters(): SubscriptionFeedFilters {
        val state = uiState.value
        return SubscriptionFeedFilters(
            showVideos = state.showSubscriptionVideos,
            showShorts = state.showSubscriptionShorts,
            showLive = state.showSubscriptionLive,
            showUpcoming = state.showSubscriptionUpcoming,
            watchedVideoIds = watchedVideoIds,
            watchedShortIds = watchedShortIds,
            unplayableVideoIds = unplayableVideoIds,
            allowedChannelIds = state.selectedGroupScope(),
            excludedShortsChannelIds = excludedShortsChannelIds,
            exclusions = exclusions(),
        )
    }

    private suspend fun render() {
        val videos = latestFeedVideos
        val filters = currentFilters()
        val sections =
            subscriptionFeedSections(
                videos = videos.withHighQualityThumbnails().withSubscriptionAvatars(channels ?: uiState.value.subscribedChannels),
                filters = filters,
                now = System.currentTimeMillis(),
            )
        val newUploads = channelsWithNewUploads(videos.filter(filters::admits), channelSeenAt, newVideosSince, startedVideoIds)
        val shownIds = videos.mapTo(HashSet(videos.size)) { it.id }
        val hasHeld = held?.any { it.id !in shownIds && filters.admits(it) } == true
        uiState.update {
            it.copy(
                recentVideos = sections.recentVideos,
                shorts = sections.shorts,
                newUploadChannelIds = newUploads,
                hasHeldVideos = hasHeld,
            )
        }
    }
}
