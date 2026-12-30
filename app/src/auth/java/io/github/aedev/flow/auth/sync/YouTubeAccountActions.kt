package io.github.aedev.flow.auth.sync

import dagger.Lazy
import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.feed.HomeFeedback
import io.github.aedev.flow.auth.history.WatchHistoryReporter
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.account.WatchKind
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends each like, dislike, subscription, "Not interested" and reminder to the account. Taps on the same video or
 * channel within [SETTLE_MS] collapse into the last one, so a quick undo sends nothing extra. A rating is also kept
 * until a read of the account shows it ([LikeSync] sends it again until then), and a subscription change until YouTube
 * answers it ([PendingWrites]).
 */
@Singleton
class YouTubeAccountActions
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val history: WatchHistoryReporter,
        private val syncState: SubscriptionSyncState,
        private val likeState: LikeSyncState,
        private val pendingWrites: PendingWrites,
        private val homeFeedback: HomeFeedback,
        private val library: Lazy<YouTubeLibrary>,
        @ApplicationScope private val scope: CoroutineScope,
    ) : AccountActions {
        private val pending = ConcurrentHashMap<String, Job>()
        private val rated = ConcurrentHashMap<String, Long>()

        /** Whether the viewer rated [videoId] in Flow so lately that a watch page read before it may still be around. */
        internal fun ratedLately(videoId: String): Boolean =
            rated[videoId]?.let { System.currentTimeMillis() - it < RATED_LATELY_MS } == true

        override fun onVideoRated(
            videoId: String,
            rating: VideoRating,
            music: Boolean,
        ) {
            val atMs = System.currentTimeMillis()
            rated[videoId] = atMs
            val account = accounts.current?.accountKey
            if (account != null) scope.launch { if (settings.mirrorActions.first()) likeState.vote(account, videoId, rating, music, atMs) }
            settle("v:$videoId") {
                if (sendRating(videoId, rating, music) && account != null) {
                    likeState.sent(account, videoId, rating, atMs)
                    likeState.disliked(account, videoId, rating == VideoRating.DISLIKE)
                    if (rating != VideoRating.LIKE) library.get().dropLikes(setOf(videoId))
                }
            }
        }

        override fun onLikesChanged(
            videos: Map<String, Boolean>,
            liked: Boolean,
        ) {
            val account = accounts.current?.accountKey ?: return
            val rating = if (liked) VideoRating.LIKE else VideoRating.NONE
            val atMs = System.currentTimeMillis()
            videos.keys.forEach { id ->
                rated[id] = atMs
                pending.remove("v:$id")?.cancel()
            }
            scope.launch {
                if (!settings.mirrorActions.first()) {
                    if (!liked) library.get().unlikeShown(videos.keys)
                    return@launch
                }
                likeState.votes(account, videos.mapValues { (_, music) -> PendingVote(rating, music, atMs) })
                if (!liked) library.get().dropLikes(videos.keys)
                delay(SETTLE_MS)
                for ((id, music) in videos) {
                    // Rated again meanwhile, such as by an Undo, which sends its own.
                    if (rated[id] != atMs || accounts.current?.accountKey != account) continue
                    if (sendRating(id, rating, music)) likeState.sent(account, id, rating, atMs)
                }
            }
        }

        /** Sends one rating as the account; false when YouTube did not take it. */
        internal suspend fun sendRating(
            videoId: String,
            rating: VideoRating,
            music: Boolean,
        ): Boolean = send(rateEndpoint(rating), videoTarget(videoId), music)

        override fun onSubscriptionChanged(
            channelId: String,
            subscribed: Boolean,
            music: Boolean,
            flowChannelId: String,
        ) {
            val write = PendingWrite(atMs = System.currentTimeMillis(), saved = subscribed, music = music, channelId = channelId)
            scope.launch { if (settings.mirrorActions.first()) pendingWrites.add(write) }
            settle("c:$channelId") {
                val account = accounts.current?.accountKey
                account?.let { syncState.alias(it, channelId, flowChannelId) }
                val taken = accounts.follow(channelId, subscribed, music)
                if (taken == true && account != null) syncState.sent(account, channelId, subscribed)
                if (taken != null) pendingWrites.done(write)
            }
        }

        override fun onNotInterested(
            videoId: String,
            undone: Boolean,
        ) = settle("n:$videoId") { if (undone) homeFeedback.undo(videoId) else homeFeedback.notInterested(videoId) }

        override fun onChannelHidden(
            videoId: String,
            channelId: String,
        ) = settle("h:$channelId") { homeFeedback.hideChannel(videoId, channelId) }

        override fun onChannelShown(channelId: String) = settle("h:$channelId") { homeFeedback.undo(channelId) }

        override fun onReminderChanged(
            videoId: String,
            wanted: Boolean,
        ) = settle("r:$videoId") { accounts.setReminder(videoId, wanted) }

        /** A music action goes to YouTube Music as its own web player sends it; the rest go to YouTube. */
        private suspend fun send(
            endpoint: String,
            fields: JsonObject,
            music: Boolean,
        ): Boolean {
            val result =
                if (music) {
                    accounts.call(endpoint, fields, CallPurpose.DEFAULT, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
                } else {
                    accounts.call(endpoint, fields)
                }
            return result is SignedResult.Ok
        }

        override fun onWatchProgress(
            videoId: String,
            positionMs: Long,
            durationMs: Long,
            kind: WatchKind,
        ) = history.onProgress(videoId, positionMs, kind)

        override fun onWatchPaused(
            videoId: String,
            positionMs: Long,
        ) = history.onPaused(videoId, positionMs)

        override fun onWatchClosed(
            videoId: String,
            positionMs: Long?,
        ) = history.onClosed(videoId, positionMs)

        override fun onSongStarted(
            videoId: String,
            positionOf: () -> Long?,
        ) = history.onSongStarted(videoId, positionOf)

        private fun settle(
            key: String,
            send: suspend () -> Unit,
        ) {
            pending.remove(key)?.cancel()
            pending[key] =
                scope
                    .launch {
                        delay(SETTLE_MS)
                        if (settings.mirrorActions.first()) send()
                    }.also { job -> job.invokeOnCompletion { pending.remove(key, job) } }
        }

        private companion object {
            const val SETTLE_MS = 1_500L

            /** Flow keeps a watch page for half an hour. */
            const val RATED_LATELY_MS = 40 * 60_000L

            fun rateEndpoint(rating: VideoRating): String =
                when (rating) {
                    VideoRating.LIKE -> "like/like"
                    VideoRating.DISLIKE -> "like/dislike"
                    VideoRating.NONE -> "like/removelike"
                }

            fun videoTarget(videoId: String): JsonObject = buildJsonObject { putJsonObject("target") { put("videoId", videoId) } }
        }
    }
