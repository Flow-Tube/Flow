package io.github.aedev.flow.data.repository

import android.util.Log
import android.util.LruCache
import io.github.aedev.flow.data.comments.CommentsPageResult
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.model.VideoCollaborator
import io.github.aedev.flow.data.model.needsCollaboratorResolution
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.models.YouTubeLocale
import io.github.aedev.flow.innertube.models.response.PaidPromotionLabel
import io.github.aedev.flow.innertube.models.response.PlayerResponse
import io.github.aedev.flow.innertube.models.response.VideoChapter
import io.github.aedev.flow.innertube.models.response.VideoChaptersParser
import io.github.aedev.flow.innertube.models.response.VideoHeatmap
import io.github.aedev.flow.innertube.models.response.VideoHeatmapParser
import io.github.aedev.flow.innertube.models.response.WatchMetadataResponse
import io.github.aedev.flow.innertube.pages.LiveMetadataUpdate
import io.github.aedev.flow.innertube.pages.VideoCommentsSection
import io.github.aedev.flow.innertube.pages.VideoDescriptionPage
import io.github.aedev.flow.innertube.pages.WatchPageHeader
import io.github.aedev.flow.innertube.pages.WatchPlaylistWindow
import io.github.aedev.flow.innertube.pages.YouTubeCountParser
import io.github.aedev.flow.innertube.pages.channel.ChannelHeader
import io.github.aedev.flow.innertube.pages.parseYouTubeViewCount
import io.github.aedev.flow.innertube.pages.search.resultVideos
import io.github.aedev.flow.innertube.pages.toWatchPageHeader
import io.github.aedev.flow.innertube.pages.toWatchPlaylistWindow
import io.github.aedev.flow.platform.memory.DeviceTier
import io.github.aedev.flow.player.stream.InFlightRequestCoalescer
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import io.github.aedev.flow.utils.avatarImageIdentityKey
import io.github.aedev.flow.utils.parseToTimestamp
import io.github.aedev.flow.utils.relativedate.RelativeUploadDateParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class YouTubeRepository
    @Inject
    constructor(
        private val playerPreferences: PlayerPreferences,
    ) {
        private val returnYouTubeDislikeCoalescer =
            InFlightRequestCoalescer<String, ReturnYouTubeDislikeCounts?>(
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
            )

        private val videoCategoryCoalescer =
            InFlightRequestCoalescer<String, String?>(
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
            )

        private val paidPromotionCoalescer =
            InFlightRequestCoalescer<String, PaidPromotionLabel?>(
                CoroutineScope(SupervisorJob() + Dispatchers.IO),
            )

        private val paidPromotionCache = LruCache<String, PaidPromotionAnswer>(PAID_PROMOTION_CACHE_SIZE)

        // A category never changes, so this is a plain memo rather than a short player-side cache:
        // the value is worth keeping for every video the engine has already learned from.
        private val videoCategoryCache = VideoCategoryMemo(VIDEO_CATEGORY_CACHE_SIZE)

        // The comment section, the attributed description and the related lane all read one watch
        // response, so it is fetched once per video and held for the few videos in play.
        private val watchResponses =
            WatchResponseCache<JsonElement>(
                capacity = DeviceTier.WATCH_CACHE_ENTRIES,
                scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
                identity = { YouTube.locale },
                fetch = { videoId -> YouTube.watchNextJson(videoId, watchPlaylistFor.remove(videoId)).getOrNull() },
            )

        fun watchCacheEntries(): Int = watchResponses.size()

        fun limitWatchCache(entries: Int) = watchResponses.resize(entries)

        fun trimWatchCache(keepVideoId: String?) = watchResponses.retainOnly(keepVideoId)

        // The playlist a video is about to play from, so its one watch request also brings the queue window.
        private val watchPlaylistFor = java.util.concurrent.ConcurrentHashMap<String, String>()

        // Cache for channel avatar URLs to avoid redundant network calls
        private val channelAvatarCache = LruCache<String, String>(300)
        private val videoAvatarStackCache = LruCache<String, List<String>>(300)
        private val videoCollaboratorCache = LruCache<String, List<VideoCollaborator>>(300)
        private val videoChannelMetadataCache = LruCache<String, VideoChannelMetadata>(300)

        fun trimMetadataCaches() {
            listOf(channelAvatarCache, videoAvatarStackCache, videoCollaboratorCache, videoChannelMetadataCache)
                .forEach { it.trimToSize(it.size() / 2) }
        }

        private data class VideoChannelMetadata(
            val channelId: String,
            val channelName: String,
            val avatarUrl: String,
        )

        /** A channel's avatar from a UC id, an @handle or a channel URL, read from its InnerTube header; "" on failure. */
        suspend fun fetchChannelAvatarById(channelId: String): String =
            withContext(Dispatchers.IO) {
                val reference = channelId.trim()
                if (reference.isBlank()) return@withContext ""
                channelAvatarCache[reference]?.let { return@withContext it }
                val browseId = channelBrowseId(reference) ?: return@withContext ""
                val url =
                    YouTube
                        .channelLanding(browseId)
                        .getOrNull()
                        ?.header
                        ?.avatarUrl
                        .orEmpty()
                if (url.isNotEmpty()) channelAvatarCache.put(reference, url)
                url
            }

        // A handle is not a browse id (InnerTube answers 400), so it is resolved to its UC id first.
        private suspend fun channelBrowseId(reference: String): String? {
            if (reference.startsWith("UC")) return reference
            CHANNEL_ID_IN_URL.find(reference)?.let { return it.groupValues[1] }
            val url =
                when {
                    reference.startsWith("http") -> reference
                    reference.startsWith("@") -> "https://www.youtube.com/$reference"
                    else -> "https://www.youtube.com/@$reference"
                }
            return YouTube.resolveChannelId(url).getOrNull()
        }

        /**
         * Enrich a list of [Video] objects that are missing [Video.channelThumbnailUrl]
         * by fetching avatar URLs in parallel (max 5 concurrent channel fetches).
         */
        suspend fun enrichVideosWithAvatars(videos: List<Video>): List<Video> =
            supervisorScope {
                val channelIds =
                    videos
                        .filter { it.channelThumbnailUrl.isEmpty() && it.channelId.isNotEmpty() }
                        .map { it.channelId }
                        .distinct()

                if (channelIds.isEmpty()) return@supervisorScope videos

                Log.d(TAG, "enrichVideosWithAvatars: fetching avatars for ${channelIds.size} channels")
                val avatarMap = mutableMapOf<String, String>()
                channelIds.chunked(5).forEach { batch ->
                    batch
                        .map { id ->
                            async(Dispatchers.IO) { withTimeoutOrNull(6_000L) { id to fetchChannelAvatarById(id) } }
                        }.awaitAll()
                        .forEach { pair ->
                            pair?.let { (id, url) -> if (url.isNotEmpty()) avatarMap[id] = url }
                        }
                }
                Log.d(TAG, "enrichVideosWithAvatars: resolved ${avatarMap.size}/${channelIds.size} avatars")
                if (avatarMap.isEmpty()) return@supervisorScope videos
                videos.map { video ->
                    if (video.channelThumbnailUrl.isEmpty()) {
                        avatarMap[video.channelId]?.let { avatar ->
                            video.copy(
                                channelThumbnailUrl = avatar,
                                channelThumbnailUrls = video.channelThumbnailUrls.ifEmpty { listOf(avatar) },
                            )
                        } ?: video
                    } else {
                        video
                    }
                }
            }

        suspend fun enrichMissingChannelMetadata(
            videos: List<Video>,
            limit: Int = 10,
        ): List<Video> =
            supervisorScope {
                val candidates =
                    videos
                        .filter { video -> video.id.isNotBlank() && video.needsChannelMetadata() }
                        .take(limit)
                if (candidates.isEmpty()) return@supervisorScope videos

                val semaphore = kotlinx.coroutines.sync.Semaphore(4)
                val metadataByVideoId =
                    candidates
                        .map { video ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    val metadata = resolveVideoChannelMetadata(video)
                                    if (metadata != null &&
                                        metadata.channelId.isNotBlank() &&
                                        metadata.avatarUrl.isNotBlank()
                                    ) {
                                        videoChannelMetadataCache.put(video.id, metadata)
                                    }
                                    video.id to metadata
                                }
                            }
                        }.awaitAll()
                        .mapNotNull { (videoId, metadata) ->
                            metadata?.let { videoId to it }
                        }.toMap()

                if (metadataByVideoId.isEmpty()) return@supervisorScope videos
                videos.map { video ->
                    val metadata = metadataByVideoId[video.id] ?: return@map video
                    val avatarUrl = metadata.avatarUrl.ifBlank { video.channelThumbnailUrl }
                    video.copy(
                        channelId = metadata.channelId.ifBlank { video.channelId },
                        channelName = metadata.channelName.ifBlank { video.channelName },
                        channelThumbnailUrl = avatarUrl,
                        channelThumbnailUrls =
                            if (avatarUrl.isNotBlank()) {
                                (listOf(avatarUrl) + video.channelThumbnailUrls).distinct()
                            } else {
                                video.channelThumbnailUrls
                            },
                    )
                }
            }

        private suspend fun resolveVideoChannelMetadata(video: Video): VideoChannelMetadata? {
            videoChannelMetadataCache[video.id]?.let { return it }

            val channelMetadata =
                video.channelId.takeIf { it.isNotBlank() }?.let { channelId ->
                    withTimeoutOrNull(6_000L) {
                        getChannelInfo(channelId)?.let { info ->
                            VideoChannelMetadata(
                                channelId = info.id,
                                channelName = info.title,
                                avatarUrl = info.avatarUrl,
                            )
                        }
                    }
                }

            if (channelMetadata?.avatarUrl?.isNotBlank() == true) return channelMetadata

            val watchMetadata =
                withTimeoutOrNull(5_000L) {
                    getLiveWatchMetadata(video.id, forFeed = true)?.let { result ->
                        VideoChannelMetadata(
                            channelId = result.channelId.orEmpty(),
                            channelName = result.channelName.orEmpty(),
                            avatarUrl = result.channelAvatarUrl.orEmpty(),
                        )
                    }
                }

            val merged =
                VideoChannelMetadata(
                    channelId =
                        watchMetadata?.channelId.orEmpty().ifBlank {
                            channelMetadata?.channelId.orEmpty().ifBlank { video.channelId }
                        },
                    channelName =
                        watchMetadata?.channelName.orEmpty().ifBlank {
                            channelMetadata?.channelName.orEmpty().ifBlank { video.channelName }
                        },
                    avatarUrl =
                        watchMetadata?.avatarUrl.orEmpty().ifBlank {
                            channelMetadata?.avatarUrl.orEmpty()
                        },
                )

            if (merged.avatarUrl.isNotBlank()) return merged

            val fallbackAvatar =
                merged.channelId
                    .takeIf { it.isNotBlank() }
                    ?.let { channelId ->
                        withTimeoutOrNull(6_000L) { fetchChannelAvatarById(channelId) }
                    }.orEmpty()
            return merged.copy(avatarUrl = fallbackAvatar)
        }

        /**
         * One page of plain search results as feed candidates. The native renderer already carries
         * the channel id, avatar and collaborators, so nothing is fetched per video afterwards.
         */
        suspend fun searchVideos(
            query: String,
            continuation: String? = null,
            params: String? = null,
        ): Pair<List<Video>, String?> = searchVideoPage(query, continuation, params).getOrElse { emptyList<Video>() to null }

        /** [searchVideos] that reports a failed request instead of an empty page, for callers that cache pages. */
        suspend fun searchVideoPage(
            query: String,
            continuation: String? = null,
            params: String? = null,
        ): Result<Pair<List<Video>, String?>> =
            withContext(PerformanceDispatcher.networkIO) {
                YouTube
                    .videoSearch(query, params = params, continuation = continuation)
                    .map { page ->
                        page.resultVideos().map { it.copy(isMusic = looksLikeMusicVideo(it.title, it.channelName)) } to page.continuation
                    }.onFailure { error ->
                        Log.w(TAG, "searchVideos failed for '$query': ${error::class.simpleName}: ${error.message}")
                    }
            }

        suspend fun enrichLikelyCollabAvatarStacks(
            videos: List<Video>,
            limit: Int = 10,
        ): List<Video> =
            supervisorScope {
                val candidates =
                    videos
                        .filter { it.needsCollaboratorResolution() }
                        .take(limit)

                if (candidates.isEmpty()) return@supervisorScope videos

                val fetched =
                    candidates
                        .chunked(3)
                        .flatMap { batch ->
                            batch
                                .map { video ->
                                    async(Dispatchers.IO) {
                                        val cachedCollaborators = videoCollaboratorCache[video.id]
                                        val cachedStack = videoAvatarStackCache[video.id]
                                        val (collaborators, fetchedStack) =
                                            if (cachedCollaborators != null || cachedStack != null) {
                                                cachedCollaborators.orEmpty() to cachedStack.orEmpty()
                                            } else {
                                                withTimeoutOrNull(4_000L) {
                                                    YouTube.videoOwnerCredits(video.id).getOrNull()
                                                }?.also { (items, urls) ->
                                                    if (items.isNotEmpty()) videoCollaboratorCache.put(video.id, items)
                                                    videoAvatarStackCache.put(video.id, urls)
                                                } ?: (emptyList<VideoCollaborator>() to emptyList())
                                            }
                                        val stack =
                                            collaborators
                                                .map { it.thumbnailUrl }
                                                .filter { it.isNotBlank() }
                                                .ifEmpty { fetchedStack }
                                        video.id to (collaborators to stack)
                                    }
                                }.awaitAll()
                        }.filter { (_, result) -> result.first.size > 1 || result.second.size > 1 }
                        .toMap()

                if (fetched.isEmpty()) return@supervisorScope videos

                videos.map { video ->
                    val (collaborators, stack) =
                        fetched[video.id]
                            ?: (emptyList<VideoCollaborator>() to emptyList())
                    if (stack.size <= 1 && collaborators.size <= 1) return@map video

                    val merged =
                        (stack + video.channelThumbnailUrls + video.channelThumbnailUrl)
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .distinctBy { it.avatarImageIdentityKey() }
                            .take(3)

                    if (merged.size > 1 || collaborators.size > 1) {
                        video.copy(
                            channelId = video.channelId.ifBlank { collaborators.firstOrNull()?.channelId.orEmpty() },
                            channelName =
                                collaborators
                                    .map { it.name }
                                    .filter { it.isNotBlank() }
                                    .takeIf { it.size > 1 }
                                    ?.joinToString(" and ")
                                    ?: video.channelName,
                            channelThumbnailUrl = merged.firstOrNull() ?: video.channelThumbnailUrl,
                            channelThumbnailUrls = merged.ifEmpty { video.channelThumbnailUrls },
                            collaborators = collaborators.ifEmpty { video.collaborators },
                        )
                    } else {
                        video
                    }
                }
            }

        /**
         * One video's details for a playlist or history row that is missing them: title, channel,
         * thumbnail, duration, views, upload date and the channel avatar.
         */
        suspend fun getVideo(videoId: String): Video? =
            withContext(Dispatchers.IO) {
                coroutineScope {
                    val watch = async { runCatching { watchMetadataFor(videoId, forFeed = true) }.getOrNull() }
                    val player =
                        YouTube
                            .videoSummary(videoId)
                            .onFailure { Log.w(TAG, "${it::class.simpleName}: ${it.message}") }
                            .getOrNull()
                    if (player == null) {
                        watch.cancel()
                        return@coroutineScope null
                    }
                    VideoSummaryMapper
                        .toVideo(videoId, player.orAskedAgain(videoId), watch.await()) { resolveUploadTimestamp(null, it) }
                        ?.also { video -> video.category?.let { videoCategoryCache.remember(videoId, it) } }
                }
            }

        /**
         * The mobile web client is now and then answered without the details of a public video, so the Android client is asked,
         * which carries its title, channel and length too. ERROR means the video is gone, for every client.
         */
        private suspend fun PlayerResponse.orAskedAgain(videoId: String): PlayerResponse {
            if (videoDetails != null || playabilityStatus.status == "ERROR") return this
            val again = YouTube.player(videoId, client = YouTubeClient.ANDROID, localeOverride = YouTubeLocale.EXTRACTION)
            return again.getOrNull() ?: this
        }

        /** The channel's header (id, name, avatar, description, keywords), best-effort. */
        suspend fun getChannelInfo(channelIdOrUrl: String): ChannelHeader? =
            withContext(Dispatchers.IO) {
                val value = channelIdOrUrl.trim()
                val channelId =
                    when {
                        value.startsWith("UC") -> value
                        value.startsWith("http") -> YouTube.resolveChannelId(value).getOrNull()
                        value.startsWith("@") -> YouTube.resolveChannelId("https://www.youtube.com/$value").getOrNull()
                        else -> YouTube.resolveChannelId("https://www.youtube.com/@$value").getOrNull()
                    } ?: return@withContext null
                YouTube
                    .channelLanding(channelId)
                    .onFailure { Log.w(TAG, "${it::class.simpleName}: ${it.message}") }
                    .getOrNull()
                    ?.header
            }

        /**
         * Fetches a channel's creator-declared keyword tags (+ description) and
         * feeds them to the recommendation engine — authored channel identity,
         * used for topic profiles and interest clustering. Best-effort.
         */
        suspend fun learnChannelTags(
            context: android.content.Context,
            channelId: String,
        ) {
            val info = getChannelInfo(channelId) ?: return
            val tags = info.keywords
            if (tags.isEmpty() && info.description.isNullOrBlank()) return
            io.github.aedev.flow.data.recommendation.FlowNeuroEngine
                .onChannelTagsLearned(context, channelId, tags, info.description)
        }

        /**
         * The web watch response for [videoId], fetched once and shared.
         *
         * Returns null when the request fails; callers fall back to whatever they used before
         * rather than failing the surface.
         */
        suspend fun watchNextResponse(videoId: String): JsonElement? = watchResponses.forPlayer(videoId)

        /**
         * The part of [playlistId] around [videoId], read from the watch request the player makes for
         * that video anyway. A watch response already cached without the playlist costs one request more.
         */
        suspend fun watchPlaylistWindow(
            videoId: String,
            playlistId: String,
        ): WatchPlaylistWindow? {
            fun JsonElement.window() = toWatchPlaylistWindow()?.takeIf { it.playlistId == null || it.playlistId == playlistId }
            watchResponses.cached(videoId)?.window()?.let { return it }
            if (watchResponses.cached(videoId) == null) {
                watchPlaylistFor[videoId] = playlistId
                val response = watchResponses.forPlayer(videoId)
                watchPlaylistFor.remove(videoId)
                response?.window()?.let { return it }
            }
            return YouTube.watchNextJson(videoId, playlistId).getOrNull()?.window()
        }

        /** The playlist panel's videos after continuation [token], and the token after them. */
        suspend fun watchPlaylistContinuation(token: String): Pair<List<Video>, String?>? =
            withContext(PerformanceDispatcher.networkIO) { YouTube.watchPlaylistContinuation(token).getOrNull() }

        /**
         * The typed watch response, off the one request the player already makes. Every watch
         * request goes through that cache: a second `/next` for the same video, or one to the
         * music host, returns the same page. A [forFeed] read never stores what it fetched.
         */
        private suspend fun watchMetadataFor(
            videoId: String,
            forFeed: Boolean = false,
        ): WatchMetadataResponse? {
            val response = if (forFeed) watchResponses.forFeed(videoId) else watchResponses.forPlayer(videoId)
            return response?.let(::decodeWatchMetadata)
        }

        /** Seeds [videoCategory] when a player response happened to carry the category already. */
        fun rememberVideoCategory(
            videoId: String,
            category: String,
        ) {
            videoCategoryCache.remember(videoId, category)
        }

        fun cachedVideoCategory(videoId: String): String? = videoCategoryCache.cached(videoId)

        /**
         * The creator-declared category for [videoId], e.g. "Science & Technology".
         *
         * Costs one small MWEB request, because no client that serves playable URLs returns a
         * microformat and /next carries no category at all. Cached for the process: it is a strong,
         * stable clustering signal for the recommendation engine and never changes.
         */
        suspend fun videoCategory(videoId: String): String? {
            if (videoId.isBlank()) return null
            videoCategoryCache.cached(videoId)?.let { return it }
            return videoCategoryCoalescer.run(videoId) {
                YouTube
                    .videoCategory(videoId)
                    .getOrNull()
                    ?.also { videoCategoryCache.remember(videoId, it) }
            }
        }

        /**
         * The paid promotion label for [videoId], or null when it has none or the request failed.
         * An answer is kept for the process, so seeing a video again costs nothing.
         */
        suspend fun paidPromotion(videoId: String): PaidPromotionLabel? {
            paidPromotionCache.get(videoId)?.let { return it.label }
            return paidPromotionCoalescer.run(videoId) {
                val answer = YouTube.paidPromotion(videoId)
                answer.onSuccess { paidPromotionCache.put(videoId, PaidPromotionAnswer(it)) }
                answer.getOrNull()
            }
        }

        /**
         * The rewatch curve for [videoId], or null when the video has none.
         *
         * Free: it rides the watch response the description and comments already fetch. Plenty of
         * videos have no heatmap — too new, too few views, or live — so null is ordinary.
         */
        suspend fun videoHeatmap(videoId: String): VideoHeatmap? =
            withContext(Dispatchers.IO) {
                VideoHeatmapParser.parse(watchNextResponse(videoId))
            }

        /**
         * [video] filled in from the watch response: exact view and like counts, the upload date and
         * the real description.
         *
         * Read from the cached response where there is one, so the enrichment that used to ride on a
         * second extraction now costs nothing on top of the lane fetch.
         */
        suspend fun enrichFromWatchMetadata(video: Video): Video? =
            withContext(Dispatchers.IO) {
                val response =
                    watchMetadataFor(video.id)
                        ?: return@withContext null
                mergeWatchMetadata(video, response)
            }

        /** The creator's chapters for [videoId], empty when the video has none. */
        suspend fun videoChapters(videoId: String): List<VideoChapter> =
            withContext(Dispatchers.IO) {
                VideoChaptersParser.parse(watchNextResponse(videoId))
            }

        /** The watch page description for [videoId], or null when the response could not be read. */
        suspend fun getVideoDescription(videoId: String): VideoDescriptionPage? =
            withContext(Dispatchers.IO) {
                val response = watchNextResponse(videoId) ?: return@withContext null
                YouTube.videoDescription(response, videoId).takeIf { !it.isEmpty }
            }

        /**
         * One round of the live counts a watch page refreshes; null when the request failed. Not
         * cached: every call is a deliberate poll, paced by the server's own interval.
         */
        suspend fun liveMetadataUpdate(
            videoId: String,
            continuation: String?,
        ): LiveMetadataUpdate? =
            withContext(Dispatchers.IO) {
                YouTube
                    .updatedMetadata(videoId, continuation)
                    .onFailure { Log.d(TAG, "Live metadata for $videoId failed: ${it.message}") }
                    .getOrNull()
            }

        /** The hashtags above the title and the rest of the title row, off the shared watch response. */
        suspend fun watchPageHeader(videoId: String): WatchPageHeader? =
            withContext(Dispatchers.IO) {
                watchNextResponse(videoId)?.toWatchPageHeader(videoId)
            }

        /**
         * The first page of a video's comments, in the order [sortToken] names, or the section's
         * own default when it is null. A video whose comments are turned off costs no request past
         * the watch response.
         */
        suspend fun getVideoComments(
            videoId: String,
            sortToken: String? = null,
        ): CommentsPageResult =
            withContext(Dispatchers.IO) {
                val token =
                    sortToken ?: when (val section = watchNextResponse(videoId)?.let(YouTube::commentsSection)) {
                        is VideoCommentsSection.Open -> section.token
                        VideoCommentsSection.TurnedOff -> return@withContext CommentsPageResult.DISABLED
                        null -> null
                    }
                val page = token?.let { YouTube.comments(it, videoId).getOrNull() } ?: return@withContext CommentsPageResult.EMPTY
                // A first page has just read the watch response, so this costs no second request.
                val panel =
                    if (sortToken == null && (page.sortOptions.isEmpty() || page.totalText == null)) {
                        watchNextResponse(videoId)?.let(YouTube::commentsPanelHeader)
                    } else {
                        null
                    }
                CommentsPageResult(
                    comments = page.comments,
                    continuation = page.continuation,
                    sortOptions = page.sortOptions.ifEmpty { panel?.sortOptions.orEmpty() },
                    totalText = page.totalText ?: panel?.totalText,
                    totalCount = page.totalCount ?: panel?.totalCount,
                )
            }

        suspend fun getMoreVideoComments(
            videoId: String,
            continuation: String,
        ): CommentsPageResult =
            withContext(Dispatchers.IO) {
                val page = YouTube.comments(continuation, videoId).getOrNull() ?: return@withContext CommentsPageResult.EMPTY
                CommentsPageResult(comments = page.comments, continuation = page.continuation)
            }

        /** YouTube's Timed list for [videoId], read through any token of its comment section. Empty when there is none. */
        suspend fun getTimedComments(
            videoId: String,
            sectionToken: String,
        ): CommentsPageResult =
            withContext(Dispatchers.IO) {
                YouTube
                    .timedComments(sectionToken, videoId)
                    .onFailure { Log.w(TAG, "Timed comments for $videoId failed: ${it.message}") }
                    .getOrNull()
                    ?.let { CommentsPageResult(comments = it) }
                    ?: CommentsPageResult.EMPTY
            }

        /** Null when the page could not be read. */
        suspend fun getVideoCommentReplies(
            videoId: String,
            continuation: String,
        ): CommentsPageResult? =
            withContext(Dispatchers.IO) {
                val page = YouTube.commentReplies(continuation, videoId).getOrNull() ?: return@withContext null
                CommentsPageResult(comments = page.comments, continuation = page.continuation)
            }

        /** Like and dislike counts from the Return YouTube Dislike archive. */
        data class ReturnYouTubeDislikeCounts(
            val likes: Long?,
            val dislikes: Long?,
        )

        /**
         * One request per video id: the player asks for this from both the stream load and the live
         * metadata refresh, and both want the same response.
         */
        suspend fun returnYouTubeDislikeCounts(videoId: String): ReturnYouTubeDislikeCounts? =
            returnYouTubeDislikeCoalescer.run(videoId) {
                val response = YouTube.returnYouTubeDislike(videoId).getOrNull() ?: return@run null
                ReturnYouTubeDislikeCounts(
                    likes = response.likes?.toLong()?.takeIf { it >= 0L },
                    dislikes = response.dislikes?.toLong(),
                )
            }

        data class LiveWatchMetadata(
            val title: String?,
            val channelName: String?,
            val channelId: String?,
            val channelAvatarUrl: String?,
            val subscriberCount: Long?,
            val viewCount: Long?,
            val description: String?,
            val relatedVideos: List<Video>,
        )

        suspend fun getLiveWatchMetadata(
            videoId: String,
            forFeed: Boolean = false,
        ): LiveWatchMetadata? =
            withContext(Dispatchers.IO) {
                val resp =
                    watchMetadataFor(videoId, forFeed = forFeed)
                        ?: return@withContext null
                val related = WatchMetadataVideoMapper.relatedVideos(resp)
                Log.i(
                    TAG,
                    "InnerTube watch metadata for $videoId: " +
                        "rawRelated=${resp.relatedResultCount()} parsedRelated=${related.size}",
                )
                LiveWatchMetadata(
                    title = resp.title(),
                    channelName = resp.channelName(),
                    channelId = resp.channelId(),
                    channelAvatarUrl = resp.channelAvatarUrl(),
                    subscriberCount = YouTubeCountParser.parse(resp.subscriberCountText(), YouTube.locale.hl),
                    viewCount = YouTubeCountParser.parse(resp.viewCountText(), YouTube.locale.hl),
                    description = resp.description(),
                    relatedVideos = related,
                )
            }

        /**
         * The channel a video belongs to, off the watch response the description and comments already
         * fetch. Its owner is the channel people see, where a player response can name a hidden one.
         */
        internal suspend fun watchChannel(videoId: String): WatchChannel? =
            withContext(Dispatchers.IO) {
                watchMetadataFor(videoId)?.let { watchChannelOf(it, YouTube.locale.hl) }
            }

        /**
         * Light related-video harvest (InnerTube /next, no stream resolution). A home lane seed passes
         * [forFeed] so it never evicts what the player holds.
         */
        suspend fun getRelatedCandidates(
            videoId: String,
            forFeed: Boolean = false,
        ): List<Video> =
            withContext(Dispatchers.IO) {
                val resp =
                    watchMetadataFor(videoId, forFeed = forFeed)
                        ?: return@withContext emptyList()
                enrichLikelyCollabAvatarStacks(WatchMetadataVideoMapper.relatedVideos(resp))
                    .filter { it.id.isNotBlank() && it.id != videoId }
                    .distinctBy { it.id }
            }

        suspend fun refreshVideoMetadata(video: Video): Video? =
            withContext(Dispatchers.IO) {
                val response = watchMetadataFor(video.id, forFeed = true) ?: return@withContext null
                mergeWatchMetadata(video, response)
            }

        suspend fun getLiveRelatedVideosBySearch(
            videoId: String,
            title: String?,
            channelName: String?,
        ): List<Video> =
            withContext(Dispatchers.IO) {
                val query =
                    listOfNotNull(
                        channelName?.takeIf { it.isNotBlank() },
                        title?.takeIf { it.isNotBlank() },
                    ).joinToString(" ").takeIf { it.isNotBlank() } ?: return@withContext emptyList()
                val videos =
                    withTimeoutOrNull(8_000L) { searchVideos(query).first }
                        .orEmpty()
                        .filter { it.id.isNotBlank() && it.id != videoId }
                        .distinctBy { it.id }
                        .take(20)
                Log.i(TAG, "Live related search fallback for $videoId: query='$query' results=${videos.size}")
                videos
            }

        private fun resolveUploadTimestamp(
            absoluteMillis: Long?,
            textualDate: String?,
        ): Long {
            absoluteMillis?.let { if (it > 0L) return it }
            // 0 is unknown: stamping an unreadable date as now made stale uploads win every recency sort.
            return RelativeUploadDateParser.parse(textualDate, YouTube.locale.hl) ?: 0L
        }

        companion object {
            private const val TAG = "YouTubeRepository"
            private const val VIDEO_CATEGORY_CACHE_SIZE = 500
            private const val PAID_PROMOTION_CACHE_SIZE = 100
            private val CHANNEL_ID_IN_URL = Regex("""/channel/(UC[\w-]{22})""")

            @Volatile
            private var instance: YouTubeRepository? = null

            fun getInstance(playerPreferences: io.github.aedev.flow.data.local.PlayerPreferences): YouTubeRepository =
                instance ?: synchronized(this) {
                    instance ?: YouTubeRepository(playerPreferences).also { instance = it }
                }

            fun getInstance(): YouTubeRepository =
                instance ?: error("YouTubeRepository not initialized. Call getInstance(playerPreferences) first.")
        }
    }

/** No real channel id, or no avatar that can be shown (blank, a video frame or a channel page URL). */
internal fun Video.needsChannelMetadata(): Boolean =
    channelId.isBlank() ||
        !channelId.startsWith("UC") ||
        channelThumbnailUrl.isBlank() ||
        ThumbnailUrlResolver.isUnusableChannelAvatar(channelThumbnailUrl)

internal data class WatchChannel(
    val avatarUrl: String?,
    val subscriberCount: Long?,
)

internal fun watchChannelOf(
    response: WatchMetadataResponse,
    hl: String?,
): WatchChannel =
    WatchChannel(
        avatarUrl = response.channelAvatarUrl(),
        subscriberCount = YouTubeCountParser.parse(response.subscriberCountText(), hl),
    )

internal fun mergeWatchMetadata(
    video: Video,
    response: WatchMetadataResponse,
): Video? {
    val uploadDate = response.uploadDate()?.takeIf { it.isNotBlank() } ?: return null
    // A publish time the card already knew exactly wins. Then the relative form: the absolute one is
    // a date with no time, so on its own it places every upload at midnight.
    val timestamp =
        video.timestamp.takeIf { video.timestampIsExact }
            ?: response.relativeUploadDate()?.let { RelativeUploadDateParser.parse(it, YouTube.locale.hl) }
            ?: parseToTimestamp(uploadDate)
            ?: video.timestamp
    val avatarUrl = response.channelAvatarUrl().orEmpty().ifBlank { video.channelThumbnailUrl }
    val channelId = response.channelId().orEmpty().ifBlank { video.channelId }
    return video.copy(
        title = response.title().orEmpty().ifBlank { video.title },
        channelName = response.channelName().orEmpty().ifBlank { video.channelName },
        channelId = channelId,
        channelHandle = response.channelHandle() ?: video.channelHandle.takeIf { channelId == video.channelId },
        viewCount = YouTubeCountParser.parse(response.viewCountText(), YouTube.locale.hl) ?: video.viewCount,
        likeCount = YouTubeCountParser.parse(response.likeCountText(), YouTube.locale.hl) ?: video.likeCount,
        uploadDate = uploadDate,
        timestamp = timestamp,
        description = response.description().orEmpty().ifBlank { video.description },
        channelThumbnailUrl = avatarUrl,
        channelThumbnailUrls =
            if (avatarUrl.isNotBlank()) {
                (listOf(avatarUrl) + video.channelThumbnailUrls).distinct()
            } else {
                video.channelThumbnailUrls
            },
    )
}

/**
 * An official release, told by its title and uploader conventions. Search results carry no music
 * marker of their own, and this flag makes a card download as a song and a saved playlist open in
 * the music player.
 */
internal fun looksLikeMusicVideo(
    title: String,
    channelName: String,
): Boolean {
    val channel = channelName.lowercase()
    val lowerTitle = title.lowercase()
    return channel.contains("vevo") || channel.contains(" - topic") || MUSIC_TITLE_MARKERS.any(lowerTitle::contains)
}

private val MUSIC_TITLE_MARKERS = listOf("official music video", "official video", "official audio", "(official)")

internal fun parseDurationTextToSeconds(text: String?): Int {
    if (text.isNullOrBlank()) return 0
    val parts = text.split(":").mapNotNull { it.trim().toIntOrNull() }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        1 -> parts[0]
        else -> 0
    }
}

/**
 * Process-lifetime memo for video categories. Separate from the repository so the keep/skip rules
 * can be exercised without standing one up; a category never changes, so there is no TTL.
 */
private class PaidPromotionAnswer(
    val label: PaidPromotionLabel?,
)

internal class VideoCategoryMemo(
    private val maxEntries: Int = 500,
) {
    // A plain access-ordered map rather than android.util.LruCache: that one is an Android stub in
    // a JVM test and silently returns null, which would make these rules untestable.
    private val entries =
        object : LinkedHashMap<String, String>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>): Boolean = size > maxEntries
        }

    @Synchronized
    fun cached(videoId: String): String? = videoId.takeIf { it.isNotBlank() }?.let(entries::get)

    @Synchronized
    fun remember(
        videoId: String,
        category: String,
    ) {
        if (videoId.isBlank() || category.isBlank()) return
        entries[videoId] = category
    }
}

private val watchMetadataJson = Json { ignoreUnknownKeys = true }

/** The watch response as the typed model, or null when the payload no longer matches it. */
internal fun decodeWatchMetadata(raw: JsonElement): WatchMetadataResponse? =
    runCatching { watchMetadataJson.decodeFromJsonElement(WatchMetadataResponse.serializer(), raw) }.getOrNull()

internal object WatchMetadataVideoMapper {
    fun relatedVideos(resp: WatchMetadataResponse): List<Video> =
        resp.relatedVideos(YouTube.locale.hl).mapNotNull { cv ->
            val id = cv.videoId ?: return@mapNotNull null
            val viewText = cv.viewCountText?.text()
            val uploadDateText = cv.publishedTimeText?.text() ?: ""
            Video(
                id = id,
                title = cv.title?.text() ?: "",
                channelName = cv.longBylineText?.text() ?: "",
                channelId = cv.channelId().orEmpty(),
                thumbnailUrl =
                    cv.thumbnail?.bestUrl()?.let { ThumbnailUrlResolver.normalizeVideoThumbnail(id, it) }
                        ?: ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(id),
                channelThumbnailUrl =
                    cv.channelAvatarUrl?.let(ThumbnailUrlResolver::resolveChannelAvatar).orEmpty(),
                channelThumbnailUrls = cv.collaborators.map { it.thumbnailUrl }.filter { it.isNotBlank() },
                collaborators = cv.collaborators,
                duration = if (cv.isLive) 0 else parseDurationTextToSeconds(cv.lengthText?.text()),
                viewCount = parseYouTubeViewCount(viewText),
                uploadDate = uploadDateText,
                // Video.timestamp defaults to now(), which made every related item
                // look brand new — defeating the age filter and shorts-shelf sort.
                // Parse the real age; 0 means unknown (callers fall back to text).
                timestamp = RelativeUploadDateParser.parse(uploadDateText, YouTube.locale.hl) ?: 0L,
                isLive = cv.isLive,
                isShort = cv.isShort,
                membersOnlyText = cv.membersOnlyText,
                channelHandle = cv.channelHandle,
            )
        }
}
