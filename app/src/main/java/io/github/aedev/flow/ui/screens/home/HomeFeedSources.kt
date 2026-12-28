package io.github.aedev.flow.ui.screens.home

import android.util.Log
import io.github.aedev.flow.data.local.HomeFeedCacheFilters
import io.github.aedev.flow.data.local.HomeFeedCacheRepository
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.recommendation.FlowNeuroEngine
import io.github.aedev.flow.data.recommendation.GraphSeedInput
import io.github.aedev.flow.data.recommendation.GraphSeedSelector
import io.github.aedev.flow.data.recommendation.GraphSeedSource
import io.github.aedev.flow.data.recommendation.NeighbourChannels
import io.github.aedev.flow.data.recommendation.SeedList
import io.github.aedev.flow.data.recommendation.UserBrain
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext

private const val RELATED_TTL_MS = 45L * 60L * 1000L
private const val RELATED_FETCH_CONCURRENCY = 3
private const val RELATED_FETCH_TIMEOUT_MS = 4_000L

// A list the page stopped waiting for may still arrive: one at a time, and it keeps its turn among the three.
private const val RELATED_LATE_LISTS = 1
private const val RELATED_LATE_LIMIT_MS = 20_000L

/** How long Home's first page waits for its whole related lane, the wait one of its searches gets. */
internal const val RELATED_FIRST_PAGE_MS = 6_000L

// Related lists of followed uploads fetched per Home load to teach co-watch; each upload is used once.
private const val FOLLOWED_SOURCES_PER_LOAD = 2
private const val SAVED_SEED_COOLDOWN_MS = 3L * 60L * 60L * 1000L
private const val LONG_TERM_HISTORY_MAX = 200

internal data class RelatedGraphFetchResult(
    val seedInputs: List<GraphSeedInput>,
    val seedIds: List<String>,
    val candidates: List<GraphCandidate>,
    val fetchedPerSeed: Map<String, Int>,
)

/** The seeds a load asks related lists for, with the [inputs] they were picked from. */
internal class PickedSeeds(
    val inputs: List<GraphSeedInput>,
    val ids: List<String>,
)

/**
 * Lets a page start with the first [enough] related lists to answer: [ready] holds what they brought,
 * and the fetch goes on to return the others.
 */
internal class FirstRelatedLists(
    val enough: Int,
) {
    val ready = CompletableDeferred<RelatedGraphFetchResult>()

    /** Ends the wait with nothing, for a fetch that stopped before its first lists. */
    fun close() {
        ready.complete(RelatedGraphFetchResult(emptyList(), emptyList(), emptyList(), emptyMap()))
    }
}

/**
 * Seed discovery and related-graph retrieval for the home feed.
 *
 * Unscoped, so its per-seed caches live and die with the ViewModel that injects it — the same
 * lifetime the fields had when they were members of it.
 */
class HomeFeedSources
    @Inject
    constructor(
        private val repository: YouTubeRepository,
        private val homeFeedCache: HomeFeedCacheRepository,
        private val viewHistory: ViewHistory,
        private val likedVideosRepository: LikedVideosRepository,
        private val playlistRepository: PlaylistRepository,
        private val neuroEngine: FlowNeuroEngine,
        @ApplicationScope private val lateScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    ) {
        private data class CachedRelated(
            val videos: List<Video>,
            val ts: Long,
        )

        private val relatedCache = ConcurrentHashMap<String, CachedRelated>()
        private val relatedSemaphore = Semaphore(RELATED_FETCH_CONCURRENCY)
        private val lateLists = AtomicInteger(0)
        private val savedSeedCooldown = ConcurrentHashMap<String, Long>()

        /** The brain [pickSeeds] starts from; read it before anything that holds the brain for long. */
        internal suspend fun seedPickBrain(): UserBrain = neuroEngine.seedPickBrain()

        /**
         * Picks [count] related seeds from [brain], read with [seedPickBrain]: on a first load the pick then
         * runs beside the search queries being made, where it used to wait for them.
         */
        internal suspend fun pickSeeds(
            count: Int,
            brain: UserBrain,
        ): PickedSeeds {
            val started = System.currentTimeMillis()
            val recent = historySeedInputs()
            val lasting = longTermSeedInputs()
            val read = System.currentTimeMillis()
            val ids = neuroEngine.selectRelatedSeedsFrom(brain, recent, count, lasting)
            Log.d(
                HOME_LOG_TAG,
                "Related seeds: ${recent.size + lasting.size} read in ${read - started}ms, " +
                    "${ids.size} picked in ${System.currentTimeMillis() - read}ms",
            )
            return PickedSeeds(recent + lasting, ids)
        }

        suspend fun historySeedInputs(): List<GraphSeedInput> =
            graphSeedInputsFromHistory(viewHistory.getRecentVideoHistory(HISTORY_SEED_MAX, includeShorts = false))
                .withoutDisliked()

        internal suspend fun gatherSavedSeedSources(): SavedSeedSources {
            val historySeeds =
                runCatching {
                    graphSeedInputsFromHistory(viewHistory.getRecentVideoHistory(HISTORY_SEED_MAX, includeShorts = false))
                        .withoutDisliked()
                }.getOrElse { emptyList() }
            return SavedSeedSources(historySeeds, likedSeedInputs(), playlistSeedInputs().withoutDisliked())
        }

        /** A disliked video must never open a related lane, however much of it was watched (#907). */
        private suspend fun List<GraphSeedInput>.withoutDisliked(): List<GraphSeedInput> {
            val disliked = runCatching { likedVideosRepository.dislikedVideoIds() }.getOrElse { emptySet() }
            return if (disliked.isEmpty()) this else filterNot { it.id in disliked }
        }

        /** Seeds for lasting interests: likes, saved playlists and the watches older than the recent window. */
        suspend fun longTermSeedInputs(): List<GraphSeedInput> {
            val olderHistory =
                runCatching {
                    graphSeedInputsFromHistory(
                        viewHistory.getRecentVideoHistory(LONG_TERM_HISTORY_MAX, includeShorts = false),
                        max = LONG_TERM_HISTORY_MAX,
                    ).drop(HISTORY_SEED_MAX)
                }.getOrElse { emptyList() }
            return (likedSeedInputs() + playlistSeedInputs() + olderHistory).distinctBy { it.id }.withoutDisliked()
        }

        private suspend fun likedSeedInputs(): List<GraphSeedInput> =
            runCatching {
                likedVideosRepository.getLikedVideosFlow().first().map {
                    GraphSeedInput(
                        id = it.videoId,
                        title = it.title,
                        channelId = it.channelId.orEmpty(),
                        source = GraphSeedSource.LIKED,
                        engagementWeight = 1.0,
                        timestamp = it.likedAt,
                        durationSec = 0,
                        percentWatched = 0.0,
                    )
                }
            }.getOrElse { emptyList() }

        private suspend fun playlistSeedInputs(): List<GraphSeedInput> =
            runCatching {
                playlistRepository.getSavedVideoPlaylistVideos().map {
                    GraphSeedInput(
                        id = it.id,
                        title = it.title,
                        channelId = it.channelId,
                        source = GraphSeedSource.PLAYLIST,
                        engagementWeight = 1.0,
                        timestamp = it.timestamp,
                        durationSec = it.duration,
                        percentWatched = 0.0,
                    )
                }
            }.getOrElse { emptyList() }

        fun activeSavedSeedCooldown(now: Long): Set<String> {
            savedSeedCooldown.entries.removeAll { now - it.value > SAVED_SEED_COOLDOWN_MS }
            return savedSeedCooldown.keys.toHashSet()
        }

        fun markSeedsUsed(
            seedIds: Collection<String>,
            now: Long,
        ) {
            seedIds.forEach { savedSeedCooldown[it] = now }
        }

        /** One seed's related list, through the same memory and Room caches the feed uses. */
        internal suspend fun relatedVideos(
            seedId: String,
            filters: suspend () -> HomeFeedCacheFilters,
        ): List<Video> = fetchRelatedVideos(seedId, filters)

        /**
         * Lets the related lists of up to two recent uploads of followed channels, each used once, teach
         * co-watch which channels sit beside the viewer's own ([NeighbourChannels]). Two requests at most.
         */
        suspend fun learnFromFollowed(
            subscriptionFeed: List<Video>,
            followed: Set<String>,
            filters: suspend () -> HomeFeedCacheFilters,
            now: Long = System.currentTimeMillis(),
        ) {
            if (followed.isEmpty()) return
            val known = neuroEngine.coWatchSourceIds()
            subscriptionFeed
                .asSequence()
                .filter { it.channelId in followed && it.id !in known && !it.isShort && !it.isLive && !it.isUpcoming }
                .filter { now - it.timestamp in 0..NeighbourChannels.UPLOAD_WINDOW_MS }
                .sortedByDescending { it.timestamp }
                .distinctBy { it.channelId }
                .take(FOLLOWED_SOURCES_PER_LOAD)
                .toList()
                .forEach { upload ->
                    val related = fetchRelatedVideos(upload.id, filters)
                    if (related.isNotEmpty()) neuroEngine.noteRelatedOfFollowed(upload, related)
                }
        }

        private suspend fun fetchRelatedVideos(
            seedId: String,
            filters: suspend () -> HomeFeedCacheFilters,
        ): List<Video> = relatedList(seedId, filters, RELATED_FETCH_TIMEOUT_MS).orEmpty()

        /**
         * One seed's related list, or null when no answer came in time. [wait] runs from the fetch's turn
         * among the three; with none, the caller's own deadline ends the wait.
         */
        private suspend fun relatedList(
            seedId: String,
            filters: suspend () -> HomeFeedCacheFilters,
            wait: Long?,
        ): List<Video>? {
            val ts = System.currentTimeMillis()
            relatedCache[seedId]?.takeIf { ts - it.ts < RELATED_TTL_MS }?.videos?.let { return it }

            val persisted =
                runCatching {
                    homeFeedCache.loadRelated(seedId, filters(), ts)
                }.getOrElse { emptyList() }
            if (persisted.isNotEmpty()) {
                relatedCache[seedId] = CachedRelated(persisted, ts)
                return persisted
            }
            return freshRelatedList(seedId, ts, wait)
        }

        /**
         * Asks the list. When the wait ends first the request is not thrown away with it: it goes on, and
         * its list is kept for the next load, which on a slow connection would otherwise ask and lose it again.
         */
        private suspend fun freshRelatedList(
            seedId: String,
            ts: Long,
            wait: Long?,
        ): List<Video>? {
            relatedSemaphore.acquire()
            val request =
                lateScope.async(currentCoroutineContext()[ContinuationInterceptor] ?: EmptyCoroutineContext) {
                    withTimeoutOrNull(RELATED_LATE_LIMIT_MS) { repository.getRelatedCandidates(seedId, forFeed = true) }.orEmpty()
                }
            var keptLate = false
            try {
                val videos = if (wait == null) request.await() else withTimeoutOrNull(wait) { request.await() }
                if (videos == null) {
                    keptLate = keepLate(seedId, request, ts)
                    return null
                }
                keepRelated(seedId, videos, ts)
                return videos
            } catch (cancelled: CancellationException) {
                keptLate = keepLate(seedId, request, ts)
                throw cancelled
            } finally {
                if (!keptLate) {
                    request.cancel()
                    relatedSemaphore.release()
                }
            }
        }

        private fun keepLate(
            seedId: String,
            request: Deferred<List<Video>>,
            ts: Long,
        ): Boolean {
            if (!request.isActive) return false
            if (lateLists.incrementAndGet() > RELATED_LATE_LISTS) {
                lateLists.decrementAndGet()
                return false
            }
            request.invokeOnCompletion {
                lateLists.decrementAndGet()
                relatedSemaphore.release()
            }
            lateScope.launch { runCatching { keepRelated(seedId, request.await(), ts) } }
            return true
        }

        // A timeout returns nothing; caching that would blank the seed's lane for the whole TTL.
        private suspend fun keepRelated(
            seedId: String,
            videos: List<Video>,
            ts: Long,
        ) {
            if (videos.isEmpty()) return
            relatedCache[seedId] = CachedRelated(videos, ts)
            homeFeedCache.saveRelated(seedId, videos, ts)
        }

        /**
         * Expands seed video ids into related (/next) neighbours with graph metadata, and tells the engine
         * what each seed's own list brought the viewer, whose followed channels are [subscribed] and who has
         * [watched] those videos, before lists are merged: a seed that brings nothing is not asked again.
         *
         * [within] gives every list one deadline counted from now, as the first page does; without it each
         * list has its own wait from its turn. A seed whose list never came is not used up: it comes off
         * the rest the pick put it on.
         *
         * With [first], the lists that answer first are handed over through it as soon as there are enough,
         * and what is returned is what the others brought.
         */
        internal suspend fun fetchRelatedGraph(
            seedInputs: List<GraphSeedInput>,
            seedIds: List<String>,
            filters: suspend () -> HomeFeedCacheFilters,
            subscribed: Set<String> = emptySet(),
            watched: Set<String> = emptySet(),
            within: Long? = null,
            first: FirstRelatedLists? = null,
        ): RelatedGraphFetchResult =
            coroutineScope {
                val none = RelatedGraphFetchResult(seedInputs, emptyList(), emptyList(), emptyMap())
                if (seedIds.isEmpty()) {
                    first?.ready?.complete(none)
                    return@coroutineScope RelatedGraphFetchResult(seedInputs, seedIds, emptyList(), emptyMap())
                }
                val now = System.currentTimeMillis()
                val seedMetadata =
                    seedInputs
                        .filter { it.id in seedIds }
                        .groupBy { it.id }
                        .mapValues { (_, seeds) -> seeds.maxBy { GraphSeedSelector.scoreSeed(it, now) } }

                val answers = Channel<SeedAnswer>(Channel.UNLIMITED)
                seedIds.forEachIndexed { index, seedId ->
                    launch {
                        val seed = seedMetadata[seedId]
                        val answer =
                            if (within == null) {
                                relatedList(seedId, filters, RELATED_FETCH_TIMEOUT_MS)
                            } else {
                                withTimeoutOrNull(within) { relatedList(seedId, filters, wait = null) }
                            }
                        val videos = answer.orEmpty()
                        Log.d(
                            HOME_LOG_TAG,
                            "Related list ${index + 1} of ${seedIds.size}: ${videos.size} results after " +
                                "${System.currentTimeMillis() - now} ms${if (answer == null) ", no answer" else ""}",
                        )
                        if (seed != null && videos.isNotEmpty()) neuroEngine.noteRelatedOfWatched(seed, videos)
                        val seedScore = seed?.let { GraphSeedSelector.scoreSeed(it, now) } ?: 0.0
                        val seedCluster = seed?.let { GraphSeedSelector.clusterKey(it) } ?: "misc"
                        val candidates =
                            videos.mapIndexed { rank, video ->
                                GraphCandidate(
                                    video = video,
                                    seedId = seedId,
                                    seedScore = seedScore,
                                    graphRank = rank,
                                    seedCluster = seedCluster,
                                    seedResultCount = videos.size,
                                )
                            }
                        answers.send(SeedAnswer(seedId, candidates, answered = answer != null))
                    }
                }

                suspend fun settled(count: Int): RelatedGraphFetchResult {
                    val lists = List(count) { answers.receive() }.sortedBy { seedIds.indexOf(it.seedId) }
                    neuroEngine.releaseRelatedSeeds(lists.filterNot { it.answered }.mapTo(HashSet()) { it.seedId })
                    neuroEngine.noteSeedResults(
                        lists.associate { it.seedId to seedList(it.candidates.map { candidate -> candidate.video }, watched, now) },
                        subscribed,
                    )
                    return RelatedGraphFetchResult(
                        seedInputs = seedInputs,
                        seedIds = lists.map { it.seedId },
                        candidates = mergeGraphCandidates(lists.flatMap { it.candidates }),
                        fetchedPerSeed = lists.associate { it.seedId to it.candidates.size },
                    )
                }

                val enough = (first?.enough ?: seedIds.size).coerceIn(1, seedIds.size)
                val early = settled(enough)
                if (first == null) return@coroutineScope early
                first.ready.complete(early)
                if (enough == seedIds.size) none else settled(seedIds.size - enough)
            }

        private class SeedAnswer(
            val seedId: String,
            val candidates: List<GraphCandidate>,
            val answered: Boolean,
        )

        internal suspend fun fetchRelatedGraphCandidates(
            seedInputs: List<GraphSeedInput>,
            seedIds: List<String>,
            filters: suspend () -> HomeFeedCacheFilters,
            subscribed: Set<String> = emptySet(),
            watched: Set<String> = emptySet(),
        ): List<GraphCandidate> = fetchRelatedGraph(seedInputs, seedIds, filters, subscribed, watched).candidates
    }

/**
 * A seed's related list with the results Home could put in a lane: real videos, not [watched], not too old
 * for Home. The ones only too old are kept beside them, since an interest chip shows those.
 */
internal fun seedList(
    videos: List<Video>,
    watched: Set<String>,
    now: Long,
): SeedList {
    val unwatched = videos.filterValid().filterWatched(watched)
    return SeedList(videos.size, unwatched.filterRecentHomeSuggestion(now), unwatched)
}

/**
 * Videos on screen, usable as related-graph seeds for load-more. What a related lane put on screen is left out ([relatedPickIds]), so
 * a lane is at most one hop from something the viewer watched, searched or follows.
 */
internal fun feedSeedInputs(
    videos: List<Video>,
    now: Long,
    max: Int,
    relatedPickIds: Set<String> = emptySet(),
): List<GraphSeedInput> =
    videos
        .asSequence()
        .filter { !it.isShort && it.id.isNotBlank() && it.id !in relatedPickIds }
        .take(max)
        .map { video ->
            GraphSeedInput(
                id = video.id,
                title = video.title,
                channelId = video.channelId,
                source = GraphSeedSource.FEED,
                engagementWeight = 0.6,
                timestamp = now,
                durationSec = video.duration,
                percentWatched = 0.0,
            )
        }.toList()
