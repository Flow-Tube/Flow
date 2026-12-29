package io.github.aedev.flow.auth.probe

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.history.WatchPings
import io.github.aedev.flow.auth.history.WatchPings.asWebPlayer
import io.github.aedev.flow.auth.history.WatchProgressSync
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.playlists.editPlaylist
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.AccountBell
import io.github.aedev.flow.auth.sync.BellSetting
import io.github.aedev.flow.auth.sync.ChannelsRead
import io.github.aedev.flow.auth.sync.PendingWrite
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.auth.sync.SubscriptionImport
import io.github.aedev.flow.auth.sync.SubscriptionSync
import io.github.aedev.flow.auth.sync.WATCH_LATER_SETTLE_MS
import io.github.aedev.flow.auth.sync.WatchLaterSync
import io.github.aedev.flow.auth.sync.WatchLaterSyncState
import io.github.aedev.flow.auth.sync.WatchPageRating
import io.github.aedev.flow.auth.sync.YouTubeAccountActions
import io.github.aedev.flow.auth.sync.accountDislikes
import io.github.aedev.flow.auth.sync.follow
import io.github.aedev.flow.auth.sync.watchLaterHeld
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.local.WatchLaterCleanup
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import kotlin.math.abs

/**
 * Debug builds only: the YouTube side of the sync, checked on a phone with Flow's real code. Every run takes out what
 * it put on the account or in Flow, and says whether that worked.
 */
internal class YouTubeSyncProbe(
    private val accounts: YouTubeAccounts,
) {
    private val steps = mutableListOf<String>()

    private fun step(
        name: String,
        ok: Boolean,
        detail: Any?,
    ) {
        steps += """{"step":"$name","ok":$ok,"detail":${Json.encodeToString(detail.toString())}}"""
    }

    private fun result(): String = steps.joinToString(",", "[", "]")

    private suspend fun held(videoId: String): Boolean? {
        val fields = buildJsonObject { putJsonArray("videoIds") { add(videoId) } }
        return (
            accounts.call(
                "playlist/get_add_to_playlist",
                fields,
                CallPurpose.PERSONAL,
            ) as? SignedResult.Ok
        )?.body?.let(::watchLaterHeld)
    }

    /** YouTube takes a while to show a change, so [check] is asked again until it holds. */
    private suspend fun until(check: suspend () -> Boolean): Boolean {
        repeat(ATTEMPTS) {
            if (check()) return true
            delay(WAIT_MS)
        }
        return false
    }

    /** [videoId] saved in both lists, then taken out on YouTube alone: it leaves Flow's list and the others stay. */
    suspend fun watchLaterRun(
        videoId: String,
        sync: WatchLaterSync,
        state: WatchLaterSyncState,
        playlists: PlaylistRepository,
    ): String {
        val account = accounts.current?.accountKey
        if (account == null || held(videoId) != false || playlists.isInWatchLater(videoId)) {
            step("start", false, "signed in ${account != null}; the video must be in neither list")
            return result()
        }
        val others = playlists.savedAt(PlaylistRepository.WATCH_LATER_ID).keys
        try {
            playlists.addToWatchLater(Video(videoId, "Sync check", "", "", "", duration = 0, viewCount = 0L, uploadDate = ""))
            val savedAt = System.currentTimeMillis() - 2 * WATCH_LATER_SETTLE_MS
            playlists.removeFromWatchLater(videoId)
            playlists.restorePlaylistVideos(
                listOf(PlaylistVideoCrossRef(PlaylistRepository.WATCH_LATER_ID, videoId, -savedAt, savedAt)),
            )
            accounts.editPlaylist(WATCH_LATER, videoId, saved = true)
            step("saved on YouTube", until { held(videoId) == true }, held(videoId))
            until {
                sync.run()
                videoId in state.read(account)?.seen.orEmpty()
            }
            val record = state.read(account)
            step(
                "kept while both hold it",
                playlists.isInWatchLater(videoId) && videoId in record?.seen.orEmpty(),
                "seen ${record?.seen?.size}",
            )
            accounts.editPlaylist(WATCH_LATER, videoId, saved = false)
            step("taken out on YouTube", until { held(videoId) == false }, held(videoId))
            var removed = emptySet<String>()
            until {
                removed = sync.run()
                removed.isNotEmpty()
            }
            step("gone from Flow", removed == setOf(videoId) && !playlists.isInWatchLater(videoId), removed)
            step("the others stay", playlists.savedAt(PlaylistRepository.WATCH_LATER_ID).keys == others, "${others.size} others")
        } finally {
            playlists.removeFromWatchLater(videoId)
            accounts.editPlaylist(WATCH_LATER, videoId, saved = false)
        }
        step("cleaned up", until { held(videoId) == false }, held(videoId))
        return result()
    }

    /**
     * [videoId] saved in both lists is taken out as watched: it leaves the account's Watch later too, and Undo puts it
     * back there. [flowOnly], in Flow's list alone, goes through the same and never reaches the account.
     */
    suspend fun cleanupRun(
        videoId: String,
        flowOnly: String,
        cleanup: WatchLaterCleanup,
        feedback: VideoFeedbackUseCase,
        playlists: PlaylistRepository,
        preferences: PlayerPreferences,
    ): String {
        val ids = listOf(videoId, flowOnly)
        if (ids.any { held(it) != false || playlists.isInWatchLater(it) }) {
            step("start", false, "both videos must be in neither list")
            return result()
        }
        val wasOn = preferences.removeWatchedFromWatchLater.first()
        try {
            preferences.setRemoveWatchedFromWatchLater(true)
            step("taking out one the account lacks answers", true, accounts.editPlaylist(WATCH_LATER, flowOnly, saved = false))
            ids.forEach { playlists.addToWatchLater(Video(it, "Sync check", "", "", "", duration = 0, viewCount = 0L, uploadDate = "")) }
            accounts.editPlaylist(WATCH_LATER, videoId, saved = true)
            step("saved on YouTube", until { held(videoId) == true }, held(videoId))
            val taken = ids.flatMap { cleanup.onFinished(it) }
            step("taken out of Flow", taken.size == 2 && ids.none { playlists.isInWatchLater(it) }, taken.map { it.videoId })
            step("taken out on YouTube", until { held(videoId) == false }, held(videoId))
            feedback.restorePlaylistVideos(taken)
            step("Undo puts both back in Flow", ids.all { playlists.isInWatchLater(it) }, null)
            step("and the saved one back on YouTube", until { held(videoId) == true }, held(videoId))
            delay(WAIT_MS)
            step("the Flow-only one stays off YouTube", held(flowOnly) == false, held(flowOnly))
        } finally {
            preferences.setRemoveWatchedFromWatchLater(wasOn)
            ids.forEach {
                playlists.removeFromWatchLater(it)
                accounts.editPlaylist(WATCH_LATER, it, saved = false)
            }
        }
        step("cleaned up", until { ids.all { held(it) == false } }, ids.map { held(it) })
        return result()
    }

    /** A follow of [channelId] kept as if offline goes out with the next drain; a tap of Follow leaves nothing waiting. */
    suspend fun followRun(
        channelId: String,
        actions: YouTubeAccountActions,
        pending: PendingWrites,
        reader: SubscriptionImport,
    ): String {
        suspend fun follows(): Boolean? = (reader.read() as? ChannelsRead.Complete)?.channels?.any { it.id == channelId }
        if (follows() != false) {
            step("start", false, "the account must not follow the channel")
            return result()
        }
        try {
            pending.add(PendingWrite(atMs = System.currentTimeMillis(), saved = true, channelId = channelId))
            step("sent when the network is back", pending.drain() == 1, null)
            step("on the account", until { follows() == true }, null)
            actions.onSubscriptionChanged(channelId, subscribed = false)
            delay(WAIT_MS)
            step("nothing left waiting", pending.drain() == null, null)
            step("off the account", until { follows() == false }, null)
        } finally {
            accounts.follow(channelId, subscribed = false, music = false)
        }
        step("cleaned up", until { follows() == false }, null)
        return result()
    }

    /** [videoId] watched to [PLACE_S] as another app would report it, then opened in Flow with and without a place of its own. */
    suspend fun resumeRun(
        videoId: String,
        progress: WatchProgressSync,
        library: YouTubeLibrary,
        keep: Boolean,
    ): String {
        progress.run()
        if (progress.resumePositionMs(videoId, 0L, null) != null) {
            step("start", false, "pick a video not in the account's history")
            return result()
        }
        val flowPlayedAt = System.currentTimeMillis()
        val fields =
            buildJsonObject {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
        val player = accounts.call("player", fields, CallPurpose.PERSONAL, YouTube.liveWebClient(YouTubeClient.WEB))
        val tracking = (player as? SignedResult.Ok)?.body?.let(WatchPings::tracking)
        step("watch reported", tracking != null, "$videoId to $PLACE_S s")
        if (tracking == null) return result()
        try {
            val cpn = WatchPings.cpn()
            WatchPings.playback(tracking.playbackUrl, cpn)?.let { accounts.ping(it, videoId) }
            WatchPings.watchtime(tracking.watchtimeUrl, cpn, PLACE_S)?.let { accounts.ping(it, videoId) }
            var place: Long? = null
            val read =
                until {
                    progress.run()
                    place = progress.resumePositionMs(videoId, 0L, null)
                    place != null
                }
            step("a video new to Flow goes on from there", read && abs((place ?: 0L) - PLACE_S * 1_000) < 5_000, place)
            step("over an earlier place in Flow", progress.resumePositionMs(videoId, 20_000L, flowPlayedAt) == place, null)
            val later = progress.resumePositionMs(videoId, 20_000L, System.currentTimeMillis() + 1_000L)
            step("not over a later watch in Flow", later == null, later)
        } finally {
            if (!keep) unwatch(videoId, library)
        }
        return result()
    }

    /**
     * Plays [videoId] to the account as [variant] does, in real time, then reads the history until YouTube shows a place
     * for it: "flow" is what Flow sent before; otherwise a ping each 20 s with the elapsed time and one on pause, up to
     * the second the variant starts with, as YouTube's web player when it ends in "web".
     */
    suspend fun pingRun(
        videoId: String,
        variant: String,
    ): String {
        val fields =
            buildJsonObject {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
            }
        accounts.ensureRestoring()
        accounts.awaitRestored()
        val player = accounts.call("player", fields, CallPurpose.PERSONAL)
        val tracking = (player as? SignedResult.Ok)?.body?.let(WatchPings::tracking)
        step("tracking", tracking != null, "$variant ${player::class.simpleName}")
        if (tracking == null) return result()
        val cpn = WatchPings.cpn()
        val started = android.os.SystemClock.elapsedRealtime()

        fun rt() = (android.os.SystemClock.elapsedRealtime() - started) / 1000.0

        suspend fun watch(
            from: Double,
            to: Double,
        ) = WatchPings.watchtime(tracking.watchtimeUrl, cpn, to, fromSeconds = from)?.let { accounts.ping(it, videoId) }
        val sent = mutableListOf<Any?>()
        when (variant) {
            "flow" -> {
                delay(13_000)
                sent += WatchPings.playback(tracking.playbackUrl, cpn)?.let { accounts.ping(it, videoId) }
                sent += watch(0.0, 13.0)
                delay(30_000)
                sent += watch(13.0, 43.0)
            }

            else -> {
                // "web" sends what Flow sends now; without it, what Flow sent before naming YouTube's web player.
                val web = variant.endsWith("web")

                suspend fun send(url: HttpUrl?) =
                    url?.let { if (web) it.asWebPlayer(YouTube.locale) else it }?.let { accounts.ping(it, videoId) }
                delay(10_000)
                sent += send(WatchPings.playback(tracking.playbackUrl, cpn))
                sent += send(WatchPings.watchtime(tracking.watchtimeUrl, cpn, 10.0, elapsedSeconds = 10.0))
                var at = 10.0
                val steps = variant.takeWhile(Char::isDigit).toIntOrNull()?.let { (it - 10) / (PING_STEP_MS / 1000).toInt() } ?: PING_STEPS
                repeat(steps) {
                    delay(PING_STEP_MS)
                    val to = at + PING_STEP_MS / 1000.0
                    sent += send(WatchPings.watchtime(tracking.watchtimeUrl, cpn, to, fromSeconds = at, elapsedSeconds = rt()))
                    at = to
                }
                delay(5_000)
                sent += send(WatchPings.watchtime(tracking.watchtimeUrl, cpn, at + 5, null, at, rt(), paused = true))
            }
        }
        step("pinged", sent.all { it == true }, sent)
        var found: Any? = null
        var read = false
        repeat(READ_ROUNDS) {
            if (read) return@repeat
            read =
                until {
                    val body =
                        (
                            accounts.call(
                                "browse",
                                buildJsonObject { put("browseId", "FEhistory") },
                                CallPurpose.PERSONAL,
                            ) as? SignedResult.Ok
                        )?.body
                    val row = body?.let { historyRow(it, videoId) }
                    found =
                        when {
                            body == null -> {
                                "no answer"
                            }

                            row == null -> {
                                "not listed"
                            }

                            else -> {
                                PLACE_FIELD
                                    .findAll(row)
                                    .map { it.value }
                                    .toList()
                                    .ifEmpty { null } ?: "listed, no place"
                            }
                        }
                    found is List<*>
                }
        }
        step("place shown", read, found)
        return result()
    }

    /** The text of the history row that plays [videoId], or null when the page lists it nowhere. */
    private fun historyRow(
        node: JsonElement,
        videoId: String,
    ): String? =
        when (node) {
            is JsonObject -> {
                val row = node["lockupViewModel"] ?: node["videoRenderer"]
                val text = row?.toString()
                if (text != null && "\"$videoId\"" in text) text else node.values.firstNotNullOfOrNull { historyRow(it, videoId) }
            }

            is JsonArray -> {
                node.firstNotNullOfOrNull { historyRow(it, videoId) }
            }

            else -> {
                null
            }
        }

    /** Takes [videoId] out of the account's history. */
    suspend fun unwatch(
        videoId: String,
        library: YouTubeLibrary,
    ): String {
        library.forget(AccountList.HISTORY)
        val listed =
            library
                .read(AccountList.HISTORY)
                .first { it.videos.isNotEmpty() }
                .videos
                .any { it.id == videoId }
        library.remove(AccountList.HISTORY, setOf(videoId))
        step("taken out of history", listed, videoId)
        return result()
    }

    /** [videoId] disliked on YouTube alone, then taken back there: Flow follows each when the video is opened. */
    suspend fun dislikeRun(
        videoId: String,
        rating: WatchPageRating,
        likes: LikedVideosRepository,
    ): String {
        suspend fun page() = YouTube.watchNextJson(videoId).getOrNull()

        suspend fun rate(endpoint: String) =
            accounts.call(endpoint, buildJsonObject { putJsonObject("target") { put("videoId", videoId) } }) is SignedResult.Ok

        suspend fun opened(disliked: Boolean): Boolean =
            until { page()?.let { accountDislikes(it) == disliked && rating.onWatchPage(videoId, it) == Unit } == true }
        if (likes.getLikeState(videoId).first() != null || page()?.let(::accountDislikes) != false) {
            step("start", false, "pick a video rated on neither side")
            return result()
        }
        try {
            step("disliked on YouTube", rate("like/dislike"), null)
            opened(true)
            step("disliked in Flow", likes.getLikeState(videoId).first() == "DISLIKED", likes.getLikeState(videoId).first())
            step("taken back on YouTube", rate("like/removelike"), null)
            opened(false)
            step("taken back in Flow", likes.getLikeState(videoId).first() == null, likes.getLikeState(videoId).first())
        } finally {
            rate("like/removelike")
            likes.removeLikeState(videoId)
        }
        return result()
    }

    /** How the bells stand on each side. Reads only. */
    suspend fun bellsCount(
        reader: SubscriptionImport,
        subscriptions: SubscriptionRepository,
    ): String {
        val bells = (reader.read() as? ChannelsRead.Complete)?.bells
        val flow = subscriptions.notifyingChannelIds().first()
        val all = bells.orEmpty().filterValues { it.setting == BellSetting.ALL }.keys
        step("bells read", !bells.isNullOrEmpty(), "${bells?.size}: ${bells?.values?.groupingBy { it.setting }?.eachCount()}")
        step("every token there", bells.orEmpty().values.all { it.tokens.size == BellSetting.entries.size }, null)
        step("on in Flow", true, "${flow.size}, of them all uploads on the account ${flow.count { it in all }}")
        return result()
    }

    /** The bell of [channelId] turned on and off on YouTube, then in Flow; both sides end as they were. */
    suspend fun bellRun(
        channelId: String,
        sync: SubscriptionSync,
        reader: SubscriptionImport,
        subscriptions: SubscriptionRepository,
    ): String {
        suspend fun bell() = (reader.read() as? ChannelsRead.Complete)?.bells?.get(channelId)

        suspend fun inFlow() = channelId in subscriptions.notifyingChannelIds().first()

        suspend fun setOnYouTube(
            bell: AccountBell,
            setting: BellSetting,
        ) = accounts.call(
            "notification/modify_channel_preference",
            buildJsonObject { put("params", bell.tokens.getValue(setting)) },
            CallPurpose.PERSONAL,
        ) is SignedResult.Ok

        sync.run()
        val start = bell()
        if (start == null || start.setting == BellSetting.ALL || inFlow()) {
            step("start", false, "pick a followed channel whose bell is off on both sides; now ${start?.setting}")
            return result()
        }
        try {
            for (setting in listOf(BellSetting.ALL, start.setting)) {
                val changed = setOnYouTube(start, setting) && until { bell()?.setting == setting }
                val followed =
                    until {
                        sync.run()
                        inFlow() == (setting == BellSetting.ALL)
                    }
                step("$setting on YouTube reaches Flow", changed && followed, "changed $changed")
            }
            subscriptions.updateNotificationState(channelId, true)
            step("turned on in Flow, all uploads on YouTube", until { bell()?.setting == BellSetting.ALL }, null)
            subscriptions.updateNotificationState(channelId, false)
            step("turned off in Flow, as it was on YouTube", until { bell()?.setting == start.setting }, start.setting)
        } finally {
            subscriptions.setBellsFromAccount(mapOf(channelId to false))
            setOnYouTube(start, start.setting)
        }
        step("both as they were", until { bell()?.setting == start.setting } && !inFlow(), start.setting)
        return result()
    }

    private companion object {
        const val PING_STEPS = 2
        const val PING_STEP_MS = 20_000L
        const val READ_ROUNDS = 3
        val PLACE_FIELD = Regex("\"(startTimeSeconds|startPercent)\":\"?(\\d+)")

        const val PLACE_S = 120.0
        const val WATCH_LATER = "WL"
        const val ATTEMPTS = 12
        const val WAIT_MS = 5_000L
    }
}
