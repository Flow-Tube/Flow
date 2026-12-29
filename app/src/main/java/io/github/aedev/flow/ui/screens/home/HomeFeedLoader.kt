package io.github.aedev.flow.ui.screens.home

import android.content.Context
import android.util.Log
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.ChannelMemoryRepository
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.LiveTitlePlay
import io.github.aedev.flow.data.recommendation.NeighbourChannelsRepository
import io.github.aedev.flow.data.recommendation.NeuroLengthBand
import io.github.aedev.flow.data.recommendation.NeuroScoring
import io.github.aedev.flow.data.recommendation.RankTrace
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.subscriptions.SubscriptionFeedRepository
import io.github.aedev.flow.ui.screens.home.chips.HomeChipFeeds
import io.github.aedev.flow.utils.NetworkState
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import io.github.aedev.flow.utils.traced
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeoutOrNull

private data class Wave1FeedResults(
    val discovery: List<Pair<String, List<Video>>>,
    val related: RelatedGraphFetchResult,
)

internal class HomeFeedLoader(
    private val scope: CoroutineScope,
    private val session: HomeFeedSession,
    private val appContext: Context,
    private val repository: YouTubeRepository,
    private val subscriptionRepository: SubscriptionRepository,
    private val subscriptionFeedRepository: SubscriptionFeedRepository,
    private val playerPreferences: PlayerPreferences,
    private val feedSources: HomeFeedSources,
    private val persistentHomeFeedCache: HomeFeedCacheRepository,
    private val channelMemory: ChannelMemoryRepository,
    private val neighbourChannels: NeighbourChannelsRepository,
    private val laneYield: HomeLaneYieldRecorder,
    private val recentPlays: suspend () -> List<LiveTitlePlay>,
    private val recentLengths: suspend () -> List<NeuroLengthBand.Play>,
    private val chipFeeds: HomeChipFeeds,
    private val snapshotRecorder: HomeSnapshotRecorder,
    private val enricher: HomeChannelEnricher,
    private val wave2: HomeWave2Discovery,
    private val lateMerges: HomeLateMerges,
    private val firstRound: HomeFirstRound,
    private val onRefreshFailed: () -> Unit,
) {
    private companion object {
        const val SNAPSHOT_FEED_DEBOUNCE_MS = 2_000L

        // Trace section the Home refresh benchmark reads (#1301).
        const val TRACE_WAVE1 = "home.wave1"
    }

    private val uiState = session.uiState
    private var feedJob: Job? = null
    private var visibleMetadataJob: Job? = null
    private var laterRelated: Deferred<RelatedGraphFetchResult?>? = null
    private var snapshotFeedJob: Job? = null

    val isLoadRunning: Boolean get() = feedJob?.isActive == true

    fun hydratePersistentHomeFeed() {
        scope.launch(PerformanceDispatcher.networkIO) {
            val cachedCards =
                runCatching {
                    persistentHomeFeedCache.loadLastFeedCards(session.cacheFilters())
                }.getOrElse { emptyList() }
            if (cachedCards.isEmpty()) return@launch
            val cached = cachedCards.map { it.video }
            // Cards the viewer already had on screen are old news; only the rest come back (#1447), unless offline.
            val feedHistory = runCatching { FlowNeuroEngine.getBrainSnapshot().feedHistory }.getOrDefault(emptyMap())
            val launchCards =
                cachedCardsAtLaunch(
                    cached = cached.filterWatched(session.watchedVideoIds.value),
                    isOnline = NetworkState.isOnline(appContext),
                ) { (feedHistory[it]?.showCount ?: 0) > 0 }
            if (launchCards.isEmpty()) return@launch

            // Shown before any network call: the collaboration avatars fill in after (#1301).
            var shownIds = emptyList<String>()
            uiState.update { state ->
                if (state.videos.isNotEmpty()) return@update state
                val videos = launchCards
                shownIds = videos.map { it.id }
                session.cachedOnScreenIds = shownIds.toSet()
                HomeFeedCache.update(videos, state.shorts)
                state.copy(
                    videos = videos,
                    origins = state.origins + originsOfSaved(cachedCards),
                    isFlowFeed = true,
                    error = null,
                    lastRefreshTime = System.currentTimeMillis(),
                )
            }
            if (shownIds.isEmpty()) return@launch
            val hydratedCached = repository.enrichLikelyCollabAvatarStacks(cached, limit = 8)
            if (hydratedCached != cached) {
                val hydratedById = hydratedCached.associateBy { it.id }
                uiState.update { state ->
                    if (state.videos.map { it.id } != shownIds) return@update state
                    state.copy(videos = state.videos.map { hydratedById[it.id] ?: it })
                }
            }
            enricher.enrichVisibleChannelMetadata(hydratedCached)?.let {
                persistentHomeFeedCache.saveLastFeed(it, uiState.value.origins)
            }
        }
    }

    /** Stops the load and its late work, for a Home that is about to show another feed. */
    fun cancel() {
        wave2.cancel()
        feedJob?.cancel()
        lateMerges.cancelStoreRefreshes()
        lateMerges.cancelSavedInterest()
        visibleMetadataJob?.cancel()
        uiState.update { it.copy(pendingFeed = null) }
    }

    fun loadFlowFeed(forceRefresh: Boolean = false) {
        if (uiState.value.isLoading && !forceRefresh) return

        wave2.cancel()
        feedJob?.cancel()
        laterRelated?.cancel()
        lateMerges.cancelStoreRefreshes()
        visibleMetadataJob?.cancel()
        session.feedGeneration++
        uiState.update { it.copy(isLoading = true, error = null) }

        feedJob =
            scope.launch(PerformanceDispatcher.networkIO) {
                try {
                    session.discoveryQueries.clear()
                    session.searchPages.reset()
                    // A refresh restarts the discovery tree at its roots (broad pass);
                    // load-more regenerations then dig deeper per cluster.
                    FlowNeuroEngine.allowLive(laneYield.liveStrength())
                    FlowNeuroEngine.backfillLivePlays(recentPlays)
                    FlowNeuroEngine.syncLengthBand(recentLengths)
                    val laneMix = laneYield.mix()
                    val (firstSearches, firstSeeds) = laneMix.fetches(firstRound.queryCount, firstRound.seedsAsked)
                    // Making the queries holds the brain for as long as it takes: the seeds are picked beside it.
                    val seedBrain = feedSources.seedPickBrain()
                    val seedPick =
                        async {
                            try {
                                feedSources.pickSeeds(firstSeeds, seedBrain)
                            } catch (cancellation: CancellationException) {
                                throw cancellation
                            } catch (e: Exception) {
                                Log.d(HOME_LOG_TAG, "Related seeds failed: ${e.message}")
                                null
                            }
                        }
                    session.discoveryQueries.addAll(FlowNeuroEngine.generateDiscoveryQueries(resetDepth = true))
                    session.currentQueryIndex = 0

                    val userSubs = session.subscriptionScope().boosted
                    val region = playerPreferences.trendingRegion.first()
                    val fetchStart = System.currentTimeMillis()

                    // ── Wave 1: first queries + related lanes (see HomeFirstRound); subscriptions come from the store ──
                    val wave1QueryCount = session.discoveryQueries.size.coerceAtMost(firstSearches)
                    val wave1Queries = session.discoveryQueries.take(wave1QueryCount)
                    session.currentQueryIndex = wave1QueryCount

                    val results =
                        traced(TRACE_WAVE1) {
                            supervisorScope {
                                val deferredDiscovery =
                                    async {
                                        wave1Queries
                                            .map { query ->
                                                async {
                                                    query to
                                                        runCatching {
                                                            withTimeoutOrNull(
                                                                HOME_SEARCH_TIMEOUT_MS,
                                                            ) { session.searchPages.firstPage(query) }
                                                        }.getOrNull().orEmpty()
                                                }
                                            }.awaitAll()
                                    }

                                // ── Related-graph lane: harvest /next neighbours of recent positives ──
                                if (!firstRound.lanesTogether) deferredDiscovery.join()
                                // The page waits for the first lists to answer; the others join it below the cards on screen.
                                val firstLists = FirstRelatedLists(firstRound.relatedSeeds)
                                laterRelated =
                                    scope.async(PerformanceDispatcher.networkIO) {
                                        try {
                                            seedPick.await()?.let { picked ->
                                                feedSources.fetchRelatedGraph(
                                                    picked.inputs,
                                                    picked.ids,
                                                    session::cacheFilters,
                                                    userSubs,
                                                    session.watchedVideoIds.value,
                                                    within = RELATED_FIRST_PAGE_MS,
                                                    first = firstLists,
                                                )
                                            }
                                        } catch (cancellation: CancellationException) {
                                            throw cancellation
                                        } catch (e: Exception) {
                                            Log.d(HOME_LOG_TAG, "Related lists failed: ${e.message}")
                                            null
                                        } finally {
                                            firstLists.close()
                                        }
                                    }

                                Wave1FeedResults(
                                    discovery = deferredDiscovery.await(),
                                    related = firstLists.ready.await(),
                                )
                            }
                        }

                    val discoveryPairs = results.discovery
                    val rawDiscovery = discoveryPairs.flatMap { it.second }
                    val relatedFetch = results.related
                    val rawRelated = relatedFetch.candidates

                    // Stale-query feedback: queries whose results are mostly
                    // already-shown get skipped by the next generation cycle.
                    reportQueryNovelty(discoveryPairs)

                    Log.d(HOME_LOG_TAG, "Wave 1 fetch completed in ${System.currentTimeMillis() - fetchStart}ms")

                    val subAvatarMap: Map<String, String> =
                        runCatching {
                            subscriptionRepository
                                .getAllSubscriptions()
                                .first()
                                .filter {
                                    it.channelThumbnail.isNotEmpty() &&
                                        !ThumbnailUrlResolver.isUnusableChannelAvatar(it.channelThumbnail)
                                }.associate { it.channelId to it.channelThumbnail }
                        }.getOrElse { emptyMap() }

                    // Extract shorts from all sources for the shelf, ranked by FlowNeuro
                    val now = System.currentTimeMillis()
                    val brain = FlowNeuroEngine.getBrainSnapshot()
                    val taste = feedTasteProfile(brain, FlowNeuroEngine.getPersona(brain))

                    val exclusions = session.feedExclusions()
                    // Subscriptions come from the store, which is local: the network top-up runs
                    // after first paint and never holds the feed back.
                    val storedFeed =
                        if (userSubs.isEmpty()) {
                            emptyList()
                        } else {
                            runCatching { subscriptionFeedRepository.observeFeed().first() }.getOrDefault(emptyList())
                        }
                    val feedShorts =
                        (storedFeed.storedSubscriptionReels(now) + rawDiscovery.extractShorts())
                            .distinctBy { it.id }
                            .filterWatched(session.watchedShortIds.value)
                            .filterRecentHomeSuggestion(now)
                            .filterNot(exclusions::hidesFromRecommendations)
                    var rankedShorts: List<Video>? = null
                    if (feedShorts.isNotEmpty() && playerPreferences.effectiveHomeShortsShelfEnabled.first()) {
                        // A refresh replaces the shelf; appending kept the same reels at its front.
                        val ranked =
                            FlowNeuroEngine
                                .rank(feedShorts, userSubs)
                                .recentlyShownLast { NeuroScoring.isRecentlySeen(brain.feedHistory[it], now) }
                        rankedShorts = ranked
                        // Held with the feed it belongs to, so a held feed moves the grid once.
                        if (session.cachedOnScreenIds == null) uiState.update { state -> state.copy(shorts = ranked) }
                    }

                    val watched = session.watchedVideoIds.value
                    // Cached uploads only: the network refresh runs after first paint.
                    val rawMemory = runCatching { channelMemory.storedUploads(now) }.getOrDefault(emptyList())
                    val neighbours =
                        runCatching {
                            val followed =
                                subscriptionRepository.getAllSubscriptions().first().associate {
                                    it.channelId to
                                        it.channelName
                                }
                            neighbourChannels.neighbours(followed, now)
                        }.getOrDefault(emptyList())
                    val rawNeighbours = runCatching { neighbourChannels.storedUploads(neighbours, now) }.getOrDefault(emptyList())
                    val trace = if (snapshotRecorder.isRecording()) RankTrace() else null
                    session.snapshotTrace = trace
                    if (trace == null) snapshotFeedJob?.cancel()
                    val cooled = FlowNeuroEngine.cooledSubjects()
                    val lanes =
                        buildHomeFeedLanes(
                            rawSubs = storedFeed.storedSubscriptionVideos(now),
                            rawDiscovery = rawDiscovery,
                            rawMemory = rawMemory,
                            rawRelated = rawRelated,
                            rssFeed = storedFeed,
                            watched = watched,
                            exclusions = exclusions,
                            isRecentlyShown = { id -> NeuroScoring.isRecentlySeen(brain.feedHistory[id], now) },
                            timesShown = { id -> brain.feedHistory[id]?.showCount ?: 0 },
                            taste = taste,
                            now = now,
                            freshSlotTarget = dynamicFreshSubSlots(userSubs.size),
                            subAvatarMap = subAvatarMap,
                            rank = { pool -> FlowNeuroEngine.rank(pool, userSubs, trace = trace).restingLast(cooled) },
                            rankRelevant = { pool ->
                                FlowNeuroEngine.rank(pool, userSubs, NeuroScoring.LANE_RELEVANCE_FLOOR, trace)
                            },
                            share = FlowNeuroEngine::shareByInterest,
                            rawNeighbours = rawNeighbours,
                            searchOf = queriesById(discoveryPairs)::get,
                            laneMix = laneMix,
                            rareLength = FlowNeuroEngine::isRareLength,
                            live = FlowNeuroEngine::splitLive,
                        )

                    Log.d(
                        HOME_LOG_TAG,
                        "Flow candidates: subs=${lanes.subsPoolSize}, discovery=${lanes.discoveryPoolSize}, " +
                            "memory=${lanes.memoryPoolSize}, related=${rawRelated.size}, subCount=${userSubs.size}",
                    )

                    val mix =
                        assembleHomeFeed(
                            lanes = lanes,
                            onScreenIds = uiState.value.videos.mapTo(HashSet()) { it.id },
                            subCount = userSubs.size,
                            totalInteractions = brain.totalInteractions,
                            laneMix = laneMix,
                        )
                    val finalMix = mix.videos
                    session.subsBacklog = mix.subsBacklog
                    session.channelMemoryQuota = mix.quotas[FeedSource.CHANNEL_MEMORY] ?: 0
                    session.relatedPickIds.clear()
                    mix.sourceMix.items
                        .filter { it.source == FeedSource.RELATED }
                        .mapTo(session.relatedPickIds) { it.video.id }

                    if (finalMix.isEmpty()) {
                        settleWithoutFeed()
                        return@launch
                    }
                    val relatedMetrics =
                        buildRelatedLaneMetrics(
                            seedInputs = relatedFetch.seedInputs,
                            seedIds = relatedFetch.seedIds,
                            fetchedPerSeed = relatedFetch.fetchedPerSeed,
                            mergedRelatedCandidates = rawRelated,
                            filteredRelatedCandidates = lanes.relatedCandidates,
                            selectedSourceCounts = mix.selectedSourceCounts,
                            finalFeedCount = finalMix.size,
                            finalRelatedVideoIds =
                                mix.sourceMix.items
                                    .filter { it.source == FeedSource.RELATED }
                                    .mapTo(HashSet()) { it.video.id },
                            brain = brain,
                        )
                    Log.d(HOME_LOG_TAG, relatedMetrics.toLogString())

                    Log.d(
                        HOME_LOG_TAG,
                        "Flow mix: freshLane=${mix.freshAdded}, final=${finalMix.size}, " +
                            "quotas=${mix.quotas}, selected=${mix.sourceMix.sourceCounts}",
                    )

                    val sourceById = mix.sourceMix.items.associate { it.video.id to it.source }
                    val seedTitles = relatedSeedTitles(lanes.relatedCandidates, relatedFetch.seedInputs, session.relatedPickIds)
                    val searches = queriesById(discoveryPairs)
                    val laidOut =
                        rhythmBySource(
                            finalMix,
                            isSubscribed = { it.channelId in userSubs },
                            sourceOf = { sourceById[it.id] },
                            keepTop = mix.freshAdded,
                            deferExtra = true,
                            minSize = FIRST_PAGE_MIN_SIZE,
                        )
                    val subjectOrigins = pageOrigins(laidOut, sourceById::get, seedTitles, searches, userSubs)
                    val topics = FlowNeuroEngine.primaryTopics(laidOut)
                    val onBlockedTopics = FlowNeuroEngine.shownDespiteBlockedTopics(laidOut, userSubs)
                    val spacedMix =
                        repository.enrichLikelyCollabAvatarStacks(
                            notInFirstPlaces(
                                spaceBySubject(
                                    laidOut,
                                    { subjectKeys(subjectOrigins[it.id], topics[it.id]) },
                                    gap = CHANNEL_GAP,
                                    exemptTop = mix.freshAdded,
                                ),
                            ) { it.id in onBlockedTopics },
                            limit = 8,
                        )
                    val renderedIds = spacedMix.mapTo(HashSet()) { it.id }
                    val origins =
                        pageOrigins(
                            spacedMix,
                            sourceById::get,
                            seedTitles,
                            searches,
                            userSubs,
                            neighbourPointerTexts(
                                neighbours,
                            ) { a, b -> appContext.getString(R.string.home_origin_neighbour_pair, a, b) },
                        ).entered(HomeCardOrigin.Entry.FIRST_PAGE)
                    val reserveCandidates =
                        cacheRelatedCandidates(lanes.bestRelated, lanes.relatedMetadata, renderedIds) +
                            cacheCandidates(FeedSource.DISCOVERY, lanes.bestDiscovery, renderedIds)
                    var visibleFeed = emptyList<Video>()
                    val holdBack = session.cachedOnScreenIds != null
                    uiState.update { state ->
                        visibleFeed = spacedMix.filterWatched(session.watchedVideoIds.value)
                        val settled =
                            state.copy(
                                isLoading = false,
                                isRefreshing = false,
                                hasMorePages = true,
                                loadMoreFailed = false,
                                isFlowFeed = true,
                                lastRefreshTime = now,
                            )
                        if (holdBack) {
                            settled.copy(pendingFeed = HomePendingFeed(visibleFeed, rankedShorts ?: state.shorts, origins))
                        } else {
                            settled.copy(videos = visibleFeed, origins = origins)
                        }
                    }
                    HomeFeedCache.update(visibleFeed, rankedShorts ?: uiState.value.shorts)
                    persistentHomeFeedCache.saveLastFeed(spacedMix, origins)
                    persistentHomeFeedCache.saveReserve(reserveCandidates)
                    if (trace != null) {
                        snapshotRecorder.record(
                            createdAt = now,
                            subscriptions = userSubs,
                            watched = watched,
                            discovery = discoveryPairs,
                            related = relatedFetch,
                            subscriptionFeed = storedFeed,
                            memory = rawMemory,
                            page = spacedMix,
                            sourceOf = sourceById::get,
                            trace = trace,
                        )
                        recordShownFeed(trace)
                    }
                    // Its own job: feedJob ends once the feed is on screen, so a pull never waits on these lookups.
                    visibleMetadataJob =
                        scope.launch(PerformanceDispatcher.networkIO) {
                            enricher.enrichVisibleChannelMetadata(spacedMix)?.let {
                                persistentHomeFeedCache.saveLastFeed(it, origins + uiState.value.origins)
                            }
                        }

                    // Enrich (post-paint) with related neighbours of saved/watched videos.
                    laterRelated?.let { lateMerges.addLaterRelated(it, userSubs, taste) }
                    lateMerges.enrichFeedWithSavedInterest(userSubs, taste)

                    wave2.startWave2Discovery(finalMix, userSubs, taste)
                    lateMerges.startSubscriptionTopUp(userSubs, storedFeed)
                    lateMerges.startChannelMemoryRefresh(userSubs)
                    val offTopicNeighbours = rawNeighbours.map { it.channelId }.toSet() - lanes.relevantNeighbourChannels
                    lateMerges.startNeighbourRefresh(neighbours, offTopicNeighbours, storedFeed, userSubs)
                    chipFeeds.refreshChips()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (e: Exception) {
                    Log.w(HOME_LOG_TAG, "Home feed load failed: ${e::class.simpleName}: ${e.message}")
                    settleWithoutFeed()
                }
            }
    }

    /** Keeps the recorded snapshot's shown feed current as wave 2, late uploads and load-more add to it. */
    @OptIn(FlowPreview::class)
    private fun recordShownFeed(trace: RankTrace) {
        snapshotFeedJob?.cancel()
        snapshotFeedJob =
            scope.launch(PerformanceDispatcher.diskIO) {
                uiState
                    .map { it.videos }
                    .distinctUntilChanged()
                    .debounce(SNAPSHOT_FEED_DEBOUNCE_MS)
                    .collect { videos -> snapshotRecorder.recordShown(videos, uiState.value.origins, trace) }
            }
    }

    /**
     * Nothing to fall back to: the trending kiosk this used to load is retired, and the charts
     * that replaced it belong on Explore, not mixed into the feed. An empty page shows the error
     * with Retry. A feed already on screen stays, still loading more, and the viewer is told the
     * refresh failed (#1317).
     */
    private fun settleWithoutFeed() {
        session.cachedOnScreenIds = null
        val error = appContext.getString(R.string.error_failed_to_load_feed)
        val settled = uiState.updateAndGet { it.settledWithoutFeed(error) }
        if (settled.error == null) onRefreshFailed()
    }
}
