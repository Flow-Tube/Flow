package io.github.aedev.flow.auth.probe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Base64
import android.util.Log
import dagger.hilt.android.AndroidEntryPoint
import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.feed.HomeFeedback
import io.github.aedev.flow.auth.history.WatchProgressSync
import io.github.aedev.flow.auth.library.AccountHistory
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.signing.sapisidHash
import io.github.aedev.flow.auth.sync.LikeSync
import io.github.aedev.flow.auth.sync.LikeSyncState
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.auth.sync.SubscriptionImport
import io.github.aedev.flow.auth.sync.SubscriptionSync
import io.github.aedev.flow.auth.sync.WatchLaterSync
import io.github.aedev.flow.auth.sync.WatchLaterSyncState
import io.github.aedev.flow.auth.sync.WatchPageRating
import io.github.aedev.flow.auth.sync.YouTubeAccountActions
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.local.WatchLaterCleanup
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import javax.inject.Inject

/**
 * Debug builds only: sends one InnerTube request as the signed-in account, with any client, and writes the answer to
 * `files/probe/<name>.json` for `adb shell run-as … cat`. Reachable only from adb, which holds DUMP.
 *
 * `am broadcast -n <pkg>/io.github.aedev.flow.auth.probe.SignedProbeReceiver --es name home --es endpoint browse
 *   --es body64 <base64 json fields> [--es client WEB|MWEB|WEB_REMIX|TVHTML5|ANDROID|IOS] [--es host www.youtube.com]
 *   [--ez signed true] [--ez asChannel true]`
 */
@AndroidEntryPoint
class SignedProbeReceiver : BroadcastReceiver() {
    @Inject lateinit var accounts: YouTubeAccounts

    @Inject lateinit var http: OkHttpClient

    @Inject lateinit var library: AccountLibrary

    @Inject lateinit var playlists: AccountPlaylists

    @Inject lateinit var subscriptionSync: SubscriptionSync

    @Inject lateinit var subscriptionReader: SubscriptionImport

    @Inject lateinit var subscriptions: SubscriptionRepository

    @Inject lateinit var likeSync: LikeSync

    @Inject lateinit var playlistPages: YouTubePlaylistRepository

    @Inject lateinit var signer: AuthRequestSigner

    @Inject lateinit var pendingWrites: PendingWrites

    @Inject lateinit var watchProgress: WatchProgressSync

    @Inject lateinit var watchRating: WatchPageRating

    @Inject lateinit var watchLaterSync: WatchLaterSync

    @Inject lateinit var watchLaterState: WatchLaterSyncState

    @Inject lateinit var flowPlaylists: PlaylistRepository

    @Inject lateinit var likeSyncState: LikeSyncState

    @Inject lateinit var accountActions: YouTubeAccountActions

    @Inject lateinit var likedVideos: LikedVideosRepository

    @Inject lateinit var watchLaterCleanup: WatchLaterCleanup

    @Inject lateinit var feedback: VideoFeedbackUseCase

    @Inject lateinit var playerPreferences: PlayerPreferences

    @Inject lateinit var homeFeedback: HomeFeedback

    @Inject lateinit var accountHistory: AccountHistory

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        // Probes run for minutes, past the broadcast timeout, so the broadcast is not held open: Flow is on screen while a
        // probe runs, which keeps the process alive, and the result goes to a file the script waits for.
        CoroutineScope(Dispatchers.IO).launch {
            val name = intent.getStringExtra("name") ?: "probe"
            val out = File(context.filesDir, "probe").apply { mkdirs() }.resolve("$name.json")
            runCatching {
                intent.getStringExtra("sync")?.let { 200 to syncProbe(it, intent.getStringExtra("arg").orEmpty()) }
                    ?: intent.getStringExtra("list")?.let { 200 to listProbe(AccountList.valueOf(it)) }
                    ?: intent.getStringExtra("musicPlaylist")?.let { 200 to musicPlaylistProbe(it) }
                    ?: probe(intent)
            }.onSuccess { (status, body) ->
                out.writeText(body)
                Log.i(TAG, "$name -> HTTP $status, ${body.length} chars")
            }.onFailure {
                out.writeText("""{"probeError":${Json.encodeToString(it.toString())}}""")
                Log.e(TAG, "$name failed", it)
            }
        }
    }

    private suspend fun probe(intent: Intent): Pair<Int, String> {
        accounts.ensureRestoring()
        accounts.awaitRestored()
        val session = accounts.current
        val signed = intent.getBooleanExtra("signed", true)
        val asChannel = intent.getBooleanExtra("asChannel", true)
        val client = clientNamed(intent.getStringExtra("client") ?: "WEB")
        val host = intent.getStringExtra("host") ?: YouTubeAccounts.WEB_HOST
        val endpoint = intent.getStringExtra("endpoint") ?: "browse"
        val fields =
            intent
                .getStringExtra("body64")
                ?.let { Json.parseToJsonElement(String(Base64.decode(it, Base64.DEFAULT))).jsonObject }
                ?: JsonObject(emptyMap())
        val visitorData = if (signed && session != null) session.visitorData else YouTube.visitorData
        val onBehalf = session?.identity?.onBehalfOfUser.takeIf { signed && asChannel }
        val body =
            buildJsonObject {
                put("context", ContextJson.encodeToJsonElement(client.toContext(YouTube.locale, visitorData, onBehalf)))
                fields.forEach { (key, value) -> put(key, value) }
            }
        val request =
            Request
                .Builder()
                .url("https://$host/youtubei/v1/$endpoint?prettyPrint=false")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .header("X-YouTube-Client-Name", client.clientId)
                .header("X-YouTube-Client-Version", client.clientVersion)
                .header("User-Agent", client.userAgent)
                .apply {
                    if (host.endsWith("youtube.com")) header("Referer", "https://$host/")
                    if (signed && session != null) {
                        val origin = "https://${if (host.endsWith("youtube.com")) host else YouTubeAccounts.WEB_HOST}"
                        header("Cookie", session.cookies.header())
                        sapisidHash(session.cookies, origin, System.currentTimeMillis() / 1000)?.let { header("Authorization", it) }
                        header("X-Goog-AuthUser", session.authUser.toString())
                        header("X-Origin", origin)
                        header("X-Goog-Visitor-Id", session.visitorData)
                        if (asChannel) session.identity.pageId?.let { header("X-Goog-PageId", it) }
                    }
                }.build()
        return http.newCall(request).execute().use { it.code to it.body.string() }
    }

    /**
     * Runs one sync check: playlist (arg = 4 song ids, comma-separated), likes, musiclike, history, artist, subs, kinds
     * (arg = song id,video id), likesync (arg = a video neither side likes), album (arg = MPREb id), musiclib, contents (arg = video id,video id), historyremove (arg = optional video id to remove), pending (arg = video id), likedmusic, watchlater (arg = a video neither side holds), follow (arg = a channel not followed),
     * resume (arg = a video never watched; with +keep the watch stays, for a look in the player, until unwatch), dislike (arg = an unrated video), cleanup (arg = two videos in neither Watch later, comma-separated), bell (arg = a followed channel), bells,
     * notinterested, historypause, reminder (arg = a premiere), privacy.
     */
    private suspend fun syncProbe(
        test: String,
        arg: String,
    ): String {
        accounts.ensureRestoring()
        accounts.awaitRestored()
        val probe = AccountSyncProbe(accounts, playlists, library)
        return when (test) {
            "playlist" -> {
                probe.playlistRun(arg.split(','))
            }

            "likes" -> {
                probe.likesRun()
            }

            "musiclike" -> {
                probe.musicLikeRun()
            }

            "history" -> {
                probe.historyRun(arg)
            }

            "artist" -> {
                probe.artistRun(arg)
            }

            "subs" -> {
                probe.subscriptionsRun(subscriptionSync, subscriptionReader, subscriptions)
            }

            "kinds" -> {
                librarySync().kindsRun(arg.substringBefore(','), arg.substringAfter(','))
            }

            "album" -> {
                librarySync().albumRun(arg)
            }

            "contents" -> {
                librarySync().contentsRun(arg.substringBefore(','), arg.substringAfter(','), playlistPages, signer)
            }

            "notinterested" -> {
                AccountControlsProbe(accounts).notInterestedRun(homeFeedback)
            }

            "historypause" -> {
                AccountControlsProbe(accounts).historyPauseRun(accountHistory)
            }

            "reminder" -> {
                AccountControlsProbe(accounts).reminderRun(arg)
            }

            "privacy" -> {
                AccountControlsProbe(accounts).privacyRun(playlists)
            }

            "watchlater" -> {
                youTubeSync().watchLaterRun(arg, watchLaterSync, watchLaterState, flowPlaylists)
            }

            "cleanup" -> {
                youTubeSync().cleanupRun(
                    arg.substringBefore(','),
                    arg.substringAfter(','),
                    watchLaterCleanup,
                    feedback,
                    flowPlaylists,
                    playerPreferences,
                )
            }

            "follow" -> {
                youTubeSync().followRun(arg, accountActions, pendingWrites, subscriptionReader)
            }

            "resume" -> {
                youTubeSync().resumeRun(
                    arg.substringBefore('+'),
                    watchProgress,
                    library as YouTubeLibrary,
                    keep = arg.endsWith("+keep"),
                )
            }

            "pingtest" -> {
                youTubeSync().pingRun(arg.substringBefore('+'), arg.substringAfter('+'))
            }

            "unwatch" -> {
                youTubeSync().unwatch(arg, library as YouTubeLibrary)
            }

            "dislike" -> {
                youTubeSync().dislikeRun(arg, watchRating, likedVideos)
            }

            "bell" -> {
                youTubeSync().bellRun(arg, subscriptionSync, subscriptionReader, subscriptions)
            }

            "bells" -> {
                youTubeSync().bellsCount(subscriptionReader, subscriptions)
            }

            "pending" -> {
                librarySync().pendingRun(arg, pendingWrites)
            }

            "likedmusic" -> {
                librarySync().likedMusicRun(likedVideos)
            }

            "historyremove" -> {
                librarySync().historyRemoveRun(arg)
            }

            "musiclib" -> {
                librarySync().musicLibraryRun(subscriptionSync, subscriptions, subscriptionReader)
            }

            "likesync" -> {
                librarySync().likeSyncRun(arg, likeSync, likeSyncState, accountActions, likedVideos)
            }

            else -> {
                """[{"step":"unknown test $test"}]"""
            }
        }
    }

    private fun youTubeSync() = YouTubeSyncProbe(accounts)

    private fun librarySync() = LibrarySyncProbe(accounts, playlists, library as YouTubeLibrary)

    /** Reads [list] the way Flow's screens do, then asks for [LIST_PAGES] more pages, and reports each step. */
    private suspend fun listProbe(list: AccountList): String {
        accounts.ensureRestoring()
        accounts.awaitRestored()
        val steps = mutableListOf<String>()
        var last = withTimeoutOrNull(LIST_WAIT_MS) { library.read(list).first { it.videos.isNotEmpty() } } ?: AccountListRead()
        steps += step("first", last)
        repeat(LIST_PAGES) { page ->
            if (!last.hasMore) return@repeat
            val before = last.videos.size
            library.loadMore(list)
            last = withTimeoutOrNull(LIST_WAIT_MS) { library.read(list).first { it.videos.size != before || !it.hasMore } } ?: last
            steps += step("more$page", last)
        }
        return steps.joinToString(",", "[", "]")
    }

    /** Opens a YouTube Music playlist the way its page does, then reads [LIST_PAGES] next pages. */
    private suspend fun musicPlaylistProbe(playlistId: String): String {
        accounts.ensureRestoring()
        accounts.awaitRestored()
        val first = YouTubeMusicService.fetchPlaylistDetails(playlistId) ?: return """[{"step":"first","failed":true}]"""
        val steps =
            mutableListOf(
                """{"step":"first","tracks":${first.tracks.size},"trackCount":${first.trackCount},"next":${first.continuation != null}}""",
            )
        var token = first.continuation
        var loaded = first.tracks.size
        repeat(LIST_PAGES) { page ->
            val next = token ?: return@repeat
            val (tracks, after) = YouTubeMusicService.fetchPlaylistContinuation(playlistId, next) ?: return@repeat
            loaded += tracks.size
            token = after
            steps += """{"step":"more$page","tracks":$loaded,"next":${after != null}}"""
        }
        return steps.joinToString(",", "[", "]")
    }

    private fun step(
        name: String,
        read: AccountListRead,
    ): String {
        val shorts = read.videos.count { it.isShort }
        val dayRange = "${read.days.values.minOrNull()}..${read.days.values.maxOrNull()}"
        val first = Json.encodeToString(read.videos.take(3).map { it.id + " " + it.title })
        return """{"step":"$name","videos":${read.videos.size},"total":${read.total},"hasMore":${read.hasMore},""" +
            """"shorts":$shorts,"days":${read.days.size},"dayRange":"$dayRange","first":$first}"""
    }

    private fun clientNamed(name: String): YouTubeClient =
        when (name) {
            "MWEB" -> YouTubeClient.MWEB
            "WEB_REMIX" -> YouTubeClient.WEB_REMIX
            "ANDROID" -> YouTubeClient.ANDROID
            "IOS" -> YouTubeClient.IOS
            "ANDROID_MUSIC" -> YouTubeClient.ANDROID_MUSIC
            "ANDROID_MUSIC_9" -> currentMusicApp
            "TVHTML5" -> YouTubeClient.TV_TIZEN
            "WEB" -> YouTubeClient.WEB
            else -> error("unknown probe client $name")
        }

    private val currentMusicApp =
        YouTubeClient.ANDROID_MUSIC.copy(
            clientVersion = MUSIC_APP_VERSION,
            userAgent = "com.google.android.apps.youtube.music/$MUSIC_APP_VERSION (Linux; U; Android 14) gzip",
        )

    private companion object {
        const val TAG = "SignedProbe"
        const val MUSIC_APP_VERSION = "9.51.51"
        const val LIST_PAGES = 3
        const val LIST_WAIT_MS = 30_000L
        val ContextJson =
            Json {
                ignoreUnknownKeys = true
                explicitNulls = false
                encodeDefaults = true
            }
    }
}
