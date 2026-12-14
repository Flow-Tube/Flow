package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.history.WatchHistoryReporter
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
 * Sends each like, dislike and subscription change the viewer makes in Flow to the account. Taps on the same video or
 * channel within [SETTLE_MS] collapse into the last one, so a quick undo sends nothing extra. A rating is also kept
 * until a read of the account shows it ([LikeSync] sends it again until then); a subscription change that fails stays in
 * Flow until the next follow sync.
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
        @ApplicationScope private val scope: CoroutineScope,
    ) : AccountActions {
        private val pending = ConcurrentHashMap<String, Job>()

        override fun onVideoRated(
            videoId: String,
            rating: VideoRating,
            music: Boolean,
        ) {
            val atMs = System.currentTimeMillis()
            val account = accounts.current?.accountKey
            if (account != null) scope.launch { if (settings.mirrorActions.first()) likeState.vote(account, videoId, rating, music, atMs) }
            settle("v:$videoId") {
                if (sendRating(videoId, rating, music) && account != null) likeState.sent(account, mapOf(videoId to atMs))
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
        ) = settle("c:$channelId") {
            accounts.current?.accountKey?.let { syncState.alias(it, channelId, flowChannelId) }
            val endpoint = if (subscribed) "subscription/subscribe" else "subscription/unsubscribe"
            send(endpoint, buildJsonObject { putJsonArray("channelIds") { add(channelId) } }, music)
        }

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

            fun rateEndpoint(rating: VideoRating): String =
                when (rating) {
                    VideoRating.LIKE -> "like/like"
                    VideoRating.DISLIKE -> "like/dislike"
                    VideoRating.NONE -> "like/removelike"
                }

            fun videoTarget(videoId: String): JsonObject = buildJsonObject { putJsonObject("target") { put("videoId", videoId) } }
        }
    }
