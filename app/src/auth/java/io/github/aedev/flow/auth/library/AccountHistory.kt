package io.github.aedev.flow.auth.library

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.feed.sendFeedback
import io.github.aedev.flow.auth.history.WatchedTo
import io.github.aedev.flow.auth.history.parseWatchProgress
import io.github.aedev.flow.auth.session.ExpiryReason
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.historyDay
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.toWebGridPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** One page of an account list; [total] is YouTube's own count, given on a first page only. */
internal class ListPage(
    val videos: List<Video>,
    val next: String?,
    val total: Int?,
    val days: Map<String, LocalDate> = emptyMap(),
    val positions: Map<String, Long> = emptyMap(),
)

/** The account's YouTube history page: its videos, taking one out, and pausing or clearing all of it. */
@Singleton
class AccountHistory
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
    ) {
        /** What the first page read last said, and for which account. */
        internal class Noted(
            val account: String,
            val controls: HistoryControls,
        )

        private val lastNoted = MutableStateFlow<Noted?>(null)
        internal val controls: StateFlow<Noted?> = lastNoted.asStateFlow()

        /** Whether [account]'s history is paused, null while its page has not been read. */
        internal fun pausedFor(account: String?): Boolean? =
            lastNoted.value
                ?.takeIf { it.account == account }
                ?.controls
                ?.paused

        internal fun isPaused(): Boolean = pausedFor(accounts.current?.accountKey) == true

        /** Remove tokens of the history read so far, by video id: YouTube takes a watch out only by its token. */
        private val removeTokens = ConcurrentHashMap<String, String>()

        internal fun hasRemoveToken(videoId: String) = removeTokens.containsKey(videoId)

        /** The first page of the account's history as YouTube answers it, or with [token] the one it leads to. */
        internal suspend fun read(token: String? = null): JsonObject? {
            val account = accounts.current?.accountKey
            val fields = buildJsonObject { if (token == null) put("browseId", HISTORY_BROWSE_ID) else put("continuation", token) }
            val result = accounts.call("browse", fields, CallPurpose.PERSONAL, YouTube.liveWebClient(YouTubeClient.WEB))
            val body = (result as? SignedResult.Ok)?.body ?: return null
            if (token == null && account != null) parseHistoryControls(body)?.let { lastNoted.value = Noted(account, it) }
            return body
        }

        internal suspend fun page(token: String?): ListPage? {
            val body = read(token) ?: return null
            val grid = runCatching { body.toWebGridPage() }.getOrNull() ?: return null
            if (grid.loggedOut) {
                accounts.current?.let { accounts.expire(it.generation, ExpiryReason.SIGNED_OUT_RESPONSE) }
                return null
            }
            removeTokens.putAll(parseHistoryRemoveTokens(body))
            val today = LocalDate.now()
            val days = HashMap<String, LocalDate>()
            val videos =
                grid.items.mapIndexedNotNull { index, item ->
                    val video =
                        when (item) {
                            is FeedItem.VideoItem -> item.video
                            is FeedItem.ShortItem -> item.video.copy(isShort = true)
                            else -> null
                        } ?: return@mapIndexedNotNull null
                    grid.sections
                        .getOrNull(index)
                        ?.let { historyDay(it, today) }
                        ?.let { days.putIfAbsent(video.id, it) }
                    video
                }
            return ListPage(videos, grid.continuation, null, days, positions(body, videos))
        }

        private fun positions(
            body: JsonElement,
            videos: List<Video>,
        ): Map<String, Long> {
            val lengths = videos.associate { it.id to it.duration * 1_000L }
            return parseWatchProgress(body).mapValues { (id, to) ->
                when (to) {
                    is WatchedTo.Seconds -> to.value * 1_000L
                    WatchedTo.End -> lengths[id] ?: 0L
                }
            }
        }

        internal suspend fun remove(videoId: String): Boolean {
            // Removed from a card's menu before the history was opened.
            if (removeTokens.isEmpty()) page(null)
            val token = removeTokens[videoId] ?: return false
            return accounts.sendFeedback(token).also { if (it) removeTokens.remove(videoId) }
        }

        private suspend fun readMusic(): JsonObject? {
            val fields = buildJsonObject { put("browseId", MUSIC_HISTORY_BROWSE_ID) }
            val page = accounts.call("browse", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            return (page as? SignedResult.Ok)?.body
        }

        /** The songs YouTube Music lists under a day; it files older ones by week or month, which name none. */
        internal suspend fun songs(): ListPage? {
            val played = parseMusicHistory(readMusic() ?: return null, LocalDate.now())
            return ListPage(played.map { it.first }, next = null, total = null, days = played.associate { (song, day) -> song.id to day })
        }

        /** YouTube Music keeps songs in a history of its own, a song once for each day it was played. */
        internal suspend fun removeSong(songId: String): Boolean {
            val tokens = readMusic()?.let { parseMusicHistoryRemoveTokens(it, songId) }.orEmpty()
            if (tokens.isEmpty()) return false
            val removal = buildJsonObject { putJsonArray("feedbackTokens") { tokens.forEach { add(it) } } }
            return accounts.call("feedback", removal, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST) is
                SignedResult.Ok
        }

        /** Each token is read just before it is sent: the toggle's changes with every press. */
        internal suspend fun setPaused(paused: Boolean): Boolean {
            read() ?: return false
            val account = accounts.current?.accountKey ?: return false
            val noted = lastNoted.value?.takeIf { it.account == account } ?: return false
            if (noted.controls.paused == paused) return true
            if (!accounts.sendFeedback(noted.controls.toggleToken)) return false
            lastNoted.value = Noted(account, noted.controls.copy(paused = paused))
            return true
        }

        internal suspend fun clear(): Boolean {
            read() ?: return false
            val account = accounts.current?.accountKey ?: return false
            val token =
                lastNoted.value
                    ?.takeIf { it.account == account }
                    ?.controls
                    ?.clearToken ?: return false
            return accounts.sendFeedback(token).also { if (it) removeTokens.clear() }
        }

        private companion object {
            const val HISTORY_BROWSE_ID = "FEhistory"
            const val MUSIC_HISTORY_BROWSE_ID = "FEmusic_history"
        }
    }
