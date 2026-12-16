package io.github.aedev.flow.data.subscriptions

import android.util.Log
import androidx.room.withTransaction
import io.github.aedev.flow.data.innertube.RssSubscriptionService
import io.github.aedev.flow.data.innertube.SubscriptionRefreshStage
import io.github.aedev.flow.data.local.AppDatabase
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.local.dao.CacheDao
import io.github.aedev.flow.data.local.dao.SubscriptionGroupDao
import io.github.aedev.flow.data.local.entity.SubscriptionFeedEntity
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.VideoCollaborator
import io.github.aedev.flow.data.model.toUiModel
import io.github.aedev.flow.data.subscriptions.SubscriptionFeedMerger.preservingEnrichedMetadata
import io.github.aedev.flow.di.ProfileDb
import io.github.aedev.flow.notification.SubscriptionInbox
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/** One progressive step of a refresh, as the caller should render it. */
data class SubscriptionFeedRefreshProgress(
    val videos: List<Video>,
    val failedChannelIds: Set<String>,
    val failedChannelReasons: Map<String, String>,
    val processedChannels: Int,
    val totalChannels: Int,
    val stage: SubscriptionRefreshStage = SubscriptionRefreshStage.RSS,
    /** The feed is stored and the counters are done; anything after this only adds collaborations. */
    val finished: Boolean = false,
)

/**
 * The single owner of the subscription feed cache.
 *
 * Every trigger — opening the screen, the periodic in-screen refresh, app startup and the
 * background new-upload check — goes through here, so there is one staleness policy, one merge
 * implementation and one writer for `subscription_feed_cache`.
 */
@Singleton
class SubscriptionFeedRepository
    @Inject
    constructor(
        private val subscriptionRepository: SubscriptionRepository,
        private val rssSubscriptionService: RssSubscriptionService,
        private val cacheDao: CacheDao,
        @ProfileDb private val database: AppDatabase,
        private val playerPreferences: PlayerPreferences,
        private val collabIndex: ChannelCollabIndex,
        private val subscriptionGroupDao: SubscriptionGroupDao,
        private val inbox: SubscriptionInbox,
        private val lengthTopUp: SubscriptionLengthTopUp,
    ) {
        /**
         * Guards against overlapping refreshes; the screen, the startup pass and the worker can all
         * fire within the same second, and a second sweep would only duplicate the first one's work.
         */
        private val refreshLock = Mutex()

        private val collaborationsLock = Mutex()

        /** The refresh holding [refreshLock], for a caller that arrives while it runs. */
        private val running = MutableStateFlow<SubscriptionFeedRefreshProgress?>(null)

        /** Lookups for rows a running refresh shows but has not stored yet; written with those rows (#2573). */
        private val pendingLookups = LookedUpRows()

        /**
         * The stored feed. With a group's [scope], that group's rows are read on their own as well,
         * so its older uploads are not cut off by the newest rows of every other channel.
         */
        fun observeFeed(scope: Set<String>? = null): Flow<List<Video>> {
            val all = cacheDao.getSubscriptionFeed()
            val rows =
                if (scope.isNullOrEmpty() || scope.size > SCOPED_READ_MAX_CHANNELS) {
                    all
                } else {
                    combine(cacheDao.observeSubscriptionFeedForChannels(scope.toList()), all) { group, everything ->
                        (group + everything).distinctBy { it.videoId }
                    }
                }
            return combine(rows, playerPreferences.subscriptionCollaborationsEnabled) { entities, collaborations ->
                entities.filter { collaborations || it.feedChannelId.isEmpty() }.map { it.toVideo() }
            }
        }

        /**
         * Which channels are due a refresh right now; empty when everything is still fresh. With a
         * group's [scope], only that group's channels are considered.
         */
        suspend fun planRefresh(
            force: Boolean,
            scope: Set<String>? = null,
        ): SubscriptionRefreshPlan {
            val subscriptions = subscriptionRepository.getAllSubscriptions().first()
            val now = System.currentTimeMillis()
            return if (scope == null) {
                SubscriptionRefreshPlanner.plan(subscriptions = subscriptions, now = now, force = force)
            } else {
                SubscriptionRefreshPlanner.planForGroup(subscriptions, scope, now, force)
            }
        }

        /**
         * [planRefresh] for the All chip: the channels of hidden groups and of groups kept out of All are
         * skipped (#1387), unless channel groups are switched off.
         */
        suspend fun planAllRefresh(force: Boolean): SubscriptionRefreshPlan {
            val subscriptions = subscriptionRepository.getAllSubscriptions().first()
            // With groups switched off, nothing on screen says a channel is left out, so none is.
            val shown =
                if (!playerPreferences.subscriptionGroupsEnabled.first()) {
                    null
                } else {
                    allChipScope(
                        subscribedIds = subscriptions.map { it.channelId },
                        groups = subscriptionGroupDao.getAllGroupsOnce().map { it.toUiModel() },
                        hiddenGroups = playerPreferences.subscriptionHiddenGroups.first(),
                        groupsOutOfAll = playerPreferences.subscriptionGroupsOutOfAll.first(),
                    )
                }
            return SubscriptionRefreshPlanner.planForAll(subscriptions, shown, System.currentTimeMillis(), force)
        }

        /**
         * Runs [plan] and writes the result. Emits a progressively more complete feed so the caller
         * can render partial results. The channels RSS settles on its own are stored as soon as the
         * RSS stage ends; the rest are stored when the checks finish.
         *
         * Emits nothing when the plan is empty. When another refresh already holds the lock, follows
         * that one's progress instead of starting a second sweep.
         */
        fun refresh(plan: SubscriptionRefreshPlan): Flow<SubscriptionFeedRefreshProgress> =
            flow {
                if (plan.isEmpty) return@flow
                if (!refreshLock.tryLock()) {
                    Log.d(TAG, "A subscription refresh is already running; following it")
                    emitAll(
                        running.takeWhile { it != null }.filterNotNull().transformWhile {
                            emit(it)
                            !it.finished
                        },
                    )
                    return@flow
                }

                val done =
                    try {
                        runRefresh(plan) { progress ->
                            running.value = progress
                            emit(progress)
                        }
                    } finally {
                        running.value = null
                        pendingLookups.clear()
                        refreshLock.unlock()
                    }
                val toppedUp = topUpLengths(done.videos)
                if (refreshCollaborations() || toppedUp) {
                    emit(done.copy(videos = withContext(PerformanceDispatcher.diskIO) { loadCachedFeed(plan.scope) }))
                }
            }

        private suspend fun runRefresh(
            plan: SubscriptionRefreshPlan,
            publish: suspend (SubscriptionFeedRefreshProgress) -> Unit,
        ): SubscriptionFeedRefreshProgress {
            // One cutoff for the whole pass: a write that took a later one pruned rows the fetch had
            // just kept, such as a tab's "2 months ago", dated to the edge of the window (#2748).
            val notBefore = System.currentTimeMillis() - SUBSCRIPTION_CACHE_WINDOW_MS
            val cachedRows =
                withContext(PerformanceDispatcher.diskIO) {
                    plan.channelIds.chunked(SQLITE_VARIABLE_LIMIT).flatMap { cacheDao.getSubscriptionFeedForChannels(it) }
                }
            val lastFeedFetchAt =
                withContext(PerformanceDispatcher.diskIO) {
                    subscriptionRepository.getAllSubscriptions().first().associate { it.channelId to it.lastFeedFetchAt }
                }

            var previewVideos = withContext(PerformanceDispatcher.diskIO) { loadCachedFeed(plan.scope) }
            var latestChunkVideos = emptyList<Video>()
            var failedChannelIds = emptySet<String>()
            var failedChannelReasons = emptyMap<String, String>()
            var incompleteChannelIds = emptySet<String>()
            var reelIds = emptySet<String>()
            val writtenChannelIds = HashSet<String>()

            rssSubscriptionService
                .fetchSubscriptionVideos(
                    channelIds = plan.channelIds,
                    knownVideoIds = if (plan.isFullRefresh) emptySet() else cachedRows.mapTo(HashSet()) { it.videoId },
                    storedReelVerdicts = trustedReelVerdicts(cachedRows, lastFeedFetchAt),
                    readAllTabs = plan.readAllTabs,
                    notBeforeMillis = notBefore,
                ).collect { chunk ->
                    failedChannelIds = chunk.failedChannelIds
                    failedChannelReasons = chunk.failedChannelReasons
                    incompleteChannelIds = chunk.incompleteChannelIds
                    reelIds = chunk.reelIds
                    if (chunk.videos.isNotEmpty()) {
                        latestChunkVideos = chunk.videos
                        val now = System.currentTimeMillis()
                        previewVideos =
                            SubscriptionFeedMerger
                                .mergeSubscriptionFeed(
                                    freshVideos = chunk.videos,
                                    cachedVideos = previewVideos,
                                    now = now,
                                    windowMs = now - notBefore,
                                    maxItems = Int.MAX_VALUE,
                                ).withHighQualityThumbnails()
                    }
                    val settled = chunk.rssSettledChannelIds.orEmpty()
                    if (settled.isNotEmpty()) {
                        persist(
                            channelIds = plan.channelIds.filter { it in settled },
                            freshVideos = latestChunkVideos,
                            failedChannelIds = emptySet(),
                            refreshTime = System.currentTimeMillis(),
                            notBefore = notBefore,
                            dropUnfollowed = false,
                            reelIds = reelIds,
                        )
                        writtenChannelIds += settled
                        previewVideos = withContext(PerformanceDispatcher.diskIO) { loadCachedFeed(plan.scope) }
                    }
                    publish(
                        SubscriptionFeedRefreshProgress(
                            videos = previewVideos,
                            failedChannelIds = failedChannelIds,
                            failedChannelReasons = failedChannelReasons,
                            processedChannels = chunk.processedChannels,
                            totalChannels = chunk.totalChannels,
                            stage = chunk.stage,
                        ),
                    )
                }

            val remaining = plan.channelIds.filterNot { it in writtenChannelIds }
            if (remaining.isNotEmpty() || plan.isFullRefresh) {
                persist(
                    channelIds = remaining,
                    freshVideos = latestChunkVideos,
                    failedChannelIds = failedChannelIds + incompleteChannelIds,
                    refreshTime = System.currentTimeMillis(),
                    notBefore = notBefore,
                    dropUnfollowed = plan.isFullRefresh,
                    reelIds = reelIds,
                )
            }
            val done =
                SubscriptionFeedRefreshProgress(
                    videos = withContext(PerformanceDispatcher.diskIO) { loadCachedFeed(plan.scope) },
                    failedChannelIds = failedChannelIds,
                    failedChannelReasons = failedChannelReasons,
                    processedChannels = 0,
                    totalChannels = 0,
                    stage = SubscriptionRefreshStage.CHECKS,
                    finished = true,
                )
            publish(done)
            return done
        }

        /**
         * Replaces the rows of [channelIds] with their fetched and earlier rows together, and stamps
         * the ones that answered. Every other channel's rows are left as they are. [dropUnfollowed]
         * also removes the uploads of channels no longer followed, which only a full refresh may do.
         * The earlier rows are read in the same transaction as the write, so lengths the player
         * lookups stored while the refresh ran are kept rather than written back to zero (#2573).
         */
        private suspend fun persist(
            channelIds: List<String>,
            freshVideos: List<Video>,
            failedChannelIds: Set<String>,
            refreshTime: Long,
            notBefore: Long,
            dropUnfollowed: Boolean,
            reelIds: Set<String>,
        ) {
            val written = channelIds.toHashSet()
            val subscribedChannelIds =
                withContext(PerformanceDispatcher.diskIO) {
                    subscriptionRepository.getAllSubscriptions().first().mapTo(HashSet()) { it.channelId }
                }
            val (write, before) =
                withContext(PerformanceDispatcher.diskIO) {
                    database.withTransaction {
                        val prior =
                            channelIds.chunked(SQLITE_VARIABLE_LIMIT).flatMap { ids ->
                                cacheDao.getSubscriptionFeedForChannels(ids).map { it.toVideo() }
                            }
                        val merged =
                            subscriptionFeedWrite(
                                channelIds = channelIds,
                                freshVideos = freshVideos.filter { it.channelId in written },
                                cachedSlice = prior,
                                failedChannelIds = failedChannelIds,
                                subscribedChannelIds = subscribedChannelIds,
                                now = refreshTime,
                                notBefore = notBefore,
                                maxPerChannel = MAX_ROWS_PER_CHANNEL,
                                reelIds = reelIds,
                            )
                        val write = merged.copy(rows = pendingLookups.takeInto(merged.rows))
                        val deleted =
                            if (dropUnfollowed) {
                                channelIds + cacheDao.subscriptionUploadChannelIds().filterNot { it in subscribedChannelIds }
                            } else {
                                channelIds
                            }
                        deleted.chunked(SQLITE_VARIABLE_LIMIT).forEach { ids ->
                            cacheDao.deleteSubscriptionFeedForChannels(ids)
                        }
                        cacheDao.insertSubscriptionFeed(write.rows.map { it.toEntity(refreshTime) })
                        cacheDao.pruneSubscriptionFeedOlderThan(notBefore)
                        write to prior
                    }
                }
            withContext(PerformanceDispatcher.diskIO) {
                subscriptionRepository.markFeedFetched(write.fetchedChannelIds, refreshTime)
                val cachedCount = cacheDao.getSubscriptionFeedCount()
                playerPreferences.setSubscriptionLastRefresh(refreshTime, cachedCount)
                inbox.record(write.rows, before, refreshTime)
            }
            Log.i(
                TAG,
                "Persisted ${write.rows.size} rows for ${channelIds.size} channels " +
                    "(dropUnfollowed=$dropUnfollowed, failed=${failedChannelIds.size})",
            )
        }

        /**
         * Adds videos the background new-upload check discovered, without disturbing rows the feed
         * has already enriched. The channel is deliberately *not* marked as fetched: RSS alone
         * cannot see livestreams, so the feed still owes it a full pass.
         *
         * [reelVideoIds] is the caller's reel verdict for these entries, from their links or the
         * Shorts tab. Without it every seeded reel reaches the feed as an ordinary upload and stays
         * there until the channel's next full refresh, visible even with Shorts switched off (#903).
         */
        suspend fun seedFromNotificationCheck(
            channelId: String,
            channelName: String?,
            entries: List<ChannelRssEntry>,
            reelVideoIds: Set<String> = emptySet(),
        ) {
            if (entries.isEmpty()) return
            val now = System.currentTimeMillis()
            val cutoff = now - SUBSCRIPTION_CACHE_WINDOW_MS
            val rows =
                entries
                    .filter { it.publishedAtMillis > cutoff }
                    .map { entry ->
                        entry.toEntity(
                            channelId = channelId,
                            channelName = channelName,
                            cachedAt = now,
                            isShort = entry.videoId in reelVideoIds,
                        )
                    }
            if (rows.isEmpty()) return

            withContext(PerformanceDispatcher.diskIO) {
                val before = cacheDao.getSubscriptionFeedForChannels(listOf(channelId)).map { it.toVideo() }
                cacheDao.insertSubscriptionFeedIfAbsent(rows)
                inbox.record(rows.map { it.toVideo() }, before, now)
            }
            Log.d(TAG, "Seeded ${rows.size} row(s) for $channelId from the notification check")
        }

        /** The feed's stored copy of [videoId], or null when the feed has never seen it. */
        suspend fun hasCachedFeed(): Boolean = withContext(PerformanceDispatcher.diskIO) { cacheDao.getSubscriptionFeedCount() > 0 }

        suspend fun cachedVideo(videoId: String): Video? =
            withContext(PerformanceDispatcher.diskIO) { cacheDao.getSubscriptionFeedRow(videoId)?.toVideo() }

        /** Scheduled streams whose start passed within [STREAM_START_WINDOW_MS], newest first, which only a player lookup can confirm as live. */
        suspend fun streamsPastTheirStart(limit: Int): List<Video> =
            withContext(PerformanceDispatcher.diskIO) {
                val now = System.currentTimeMillis()
                cacheDao.scheduledStreamsStartedBetween(now - STREAM_START_WINDOW_MS, now, limit).map { it.toVideo() }
            }

        /** Each followed channel's newest cached upload time, for ordering channels by activity. */
        suspend fun latestUploadByChannel(): Map<String, Long> =
            withContext(PerformanceDispatcher.diskIO) {
                cacheDao.subscriptionLatestUploads().associate { it.channelId to it.latestUploadAt }
            }

        /**
         * Writes back metadata the on-demand player lookup resolved. A row a running refresh shows but
         * has not stored yet is kept for that refresh to write; the check runs in the transaction, so
         * the refresh's own write either sees the update or comes after it.
         */
        suspend fun updateEnrichedMetadata(videos: Collection<Video>) {
            if (videos.isEmpty()) return
            withContext(PerformanceDispatcher.diskIO) {
                database.withTransaction {
                    val unstored =
                        videos.filter { video ->
                            val (live, upcoming) = FeedStreamColumns.write(video)
                            cacheDao.updateSubscriptionFeedMetadata(
                                videoId = video.id,
                                title = video.title,
                                channelName = video.channelName,
                                channelId = video.channelId,
                                thumbnailUrl = video.thumbnailUrl,
                                duration = video.duration,
                                viewCount = video.viewCount,
                                isLive = live,
                                isUpcoming = upcoming,
                                uploadDate = video.uploadDate,
                                timestamp = video.timestamp,
                                timestampIsExact = video.timestampIsExact,
                            ) == 0
                        }
                    if (refreshLock.isLocked) pendingLookups.remember(unstored)
                }
            }
        }

        /**
         * Uploads Home read from channel tabs. A row RSS already stored keeps its exact publish time
         * and gains the length and counts RSS cannot give; an upload RSS has not seen yet is added.
         * The channel is not marked fetched, so the feed's own refresh schedule is unchanged.
         */
        suspend fun mergeChannelTabUploads(uploads: List<Video>) {
            if (uploads.isEmpty()) return
            val now = System.currentTimeMillis()
            val recent = uploads.filter { it.timestamp > now - SUBSCRIPTION_CACHE_WINDOW_MS }
            if (recent.isEmpty()) return
            val stored = withContext(PerformanceDispatcher.diskIO) { loadCachedFeed() }
            val (inserts, updates) = splitChannelTabUploads(recent, stored)
            withContext(PerformanceDispatcher.diskIO) {
                cacheDao.insertSubscriptionFeedIfAbsent(inserts.map { it.toEntity(now) })
                val insertedChannels = inserts.mapTo(HashSet()) { it.channelId }
                inbox.record(inserts, stored.filter { it.channelId in insertedChannels }, now)
            }
            updateEnrichedMetadata(updates)
        }

        /** Fills lengths RSS left out from the channels' own tabs (#2573). True when any row changed. */
        private suspend fun topUpLengths(rows: List<Video>): Boolean {
            val uploads = lengthTopUp.read(rows)
            if (uploads.isEmpty()) return false
            mergeChannelTabUploads(uploads)
            return true
        }

        private suspend fun loadCachedFeed(scope: Set<String>? = null): List<Video> = observeFeed(scope).first()

        /**
         * Looks a few followed channels over for collaborations someone else uploaded and stores what
         * each one shows, replacing that channel's earlier set. With the setting off, drops them all.
         * True when the stored feed changed. Runs after the refresh has released its lock and ended
         * its progress, so the screen does not wait on it.
         */
        private suspend fun refreshCollaborations(): Boolean {
            if (!collaborationsLock.tryLock()) return false
            return try {
                scanCollaborations()
            } finally {
                collaborationsLock.unlock()
            }
        }

        private suspend fun scanCollaborations(): Boolean {
            if (!playerPreferences.subscriptionCollaborationsEnabled.first()) {
                withContext(PerformanceDispatcher.diskIO) { cacheDao.deleteCollaborations() }
                return false
            }
            val followed =
                withContext(PerformanceDispatcher.diskIO) {
                    subscriptionRepository.getAllSubscriptions().first().map { it.channelId }
                }
            val found = collabIndex.scan(followed)
            if (found.isEmpty()) return false
            val now = System.currentTimeMillis()
            withContext(PerformanceDispatcher.diskIO) {
                found.forEach { (feedChannelId, collabs) ->
                    val recent = collabs.filter { it.timestamp > now - SUBSCRIPTION_CACHE_WINDOW_MS }
                    cacheDao.replaceCollaborations(feedChannelId, recent.map { it.toEntity(now, feedChannelId) })
                }
            }
            Log.i(TAG, "Collaborations: looked at ${found.size} channel(s), ${found.values.sumOf { it.size }} video(s)")
            return true
        }

        private companion object {
            const val TAG = "SubsFeedRepo"
            const val SUBSCRIPTION_FEED_LOOKBACK_DAYS = 60L
            const val SUBSCRIPTION_CACHE_WINDOW_MS = SUBSCRIPTION_FEED_LOOKBACK_DAYS * 24L * 60L * 60L * 1000L
            const val MAX_ROWS_PER_CHANNEL = 60
            const val STREAM_START_WINDOW_MS = 12L * 60L * 60L * 1000L

            /** A group read binds every id twice; this keeps it inside SQLite's 999 variables. */
            const val SCOPED_READ_MAX_CHANNELS = 400

            /** SQLite allows 999 bound variables per statement; stay comfortably below it. */
            const val SQLITE_VARIABLE_LIMIT = 500
        }
    }

/** New rows to add, and stored rows with the tab's length and counts but their own publish time. */
internal fun splitChannelTabUploads(
    uploads: List<Video>,
    stored: List<Video>,
): Pair<List<Video>, List<Video>> {
    val byId = stored.associateBy { it.id }
    val (known, unseen) = uploads.partition { it.id in byId }
    return unseen to known.map { byId.getValue(it.id).preservingEnrichedMetadata(it) }
}

private fun SubscriptionFeedEntity.toVideo() =
    Video(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = duration,
        viewCount = viewCount,
        uploadDate = uploadDate,
        timestamp = timestamp,
        timestampIsExact = timestampIsExact,
        channelThumbnailUrl = channelThumbnailUrl,
        collaborators = decodeCollaborators(collaboratorsJson),
        channelThumbnailUrls = decodeCollaborators(collaboratorsJson).map { it.thumbnailUrl }.filter { it.isNotBlank() },
        isShort = isShort,
    ).withStream(FeedStreamColumns.read(isLive, isUpcoming, timestamp, duration, System.currentTimeMillis()))

private fun Video.withStream(stream: FeedStreamColumns.Stream) =
    copy(isLive = stream.isLive, isUpcoming = stream.isUpcoming, isScheduledLive = stream.isScheduledLive)

private fun Video.toEntity(
    cachedAtMillis: Long,
    feedChannelId: String = "",
): SubscriptionFeedEntity {
    val (live, upcoming) = FeedStreamColumns.write(this)
    return SubscriptionFeedEntity(
        videoId = id,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnailUrl,
        duration = duration,
        viewCount = viewCount,
        uploadDate = uploadDate,
        timestamp = timestamp,
        channelThumbnailUrl = channelThumbnailUrl,
        isShort = isShort,
        isLive = live,
        isUpcoming = upcoming,
        cachedAt = cachedAtMillis,
        feedChannelId = feedChannelId,
        collaboratorsJson = if (collaborators.size > 1) collaboratorJson.encodeToString(collaborators) else "",
        timestampIsExact = timestampIsExact,
    )
}

private val collaboratorJson = Json { ignoreUnknownKeys = true }

private fun decodeCollaborators(json: String): List<VideoCollaborator> =
    if (json.isBlank()) {
        emptyList()
    } else {
        runCatching {
            collaboratorJson.decodeFromString<List<VideoCollaborator>>(json)
        }.getOrDefault(emptyList())
    }

private fun ChannelRssEntry.toEntity(
    channelId: String,
    channelName: String?,
    cachedAt: Long,
    isShort: Boolean,
) = SubscriptionFeedEntity(
    videoId = videoId,
    title = title,
    channelName = channelName.orEmpty(),
    channelId = channelId,
    thumbnailUrl =
        io.github.aedev.flow.utils.ThumbnailUrlResolver
            .normalizeVideoThumbnail(videoId, thumbnailUrl),
    // RSS carries neither; the feed's on-demand enrichment fills them in when the item is shown.
    duration = 0,
    viewCount = viewCount,
    uploadDate = "",
    timestamp = publishedAtMillis,
    timestampIsExact = true,
    channelThumbnailUrl = "",
    isShort = isShort,
    isLive = false,
    isUpcoming = publishedAtMillis > cachedAt + 60_000L,
    cachedAt = cachedAt,
)
