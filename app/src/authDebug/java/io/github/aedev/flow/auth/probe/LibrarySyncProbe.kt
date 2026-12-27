package io.github.aedev.flow.auth.probe

import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.history.WatchPings
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.library.parseLibrarySongs
import io.github.aedev.flow.auth.playlists.editPlaylist
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.ChannelsRead
import io.github.aedev.flow.auth.sync.LikeSync
import io.github.aedev.flow.auth.sync.LikeSyncState
import io.github.aedev.flow.auth.sync.PendingWrite
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.auth.sync.SubscriptionImport
import io.github.aedev.flow.auth.sync.SubscriptionSync
import io.github.aedev.flow.auth.sync.YouTubeAccountActions
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.VideoRating
import io.github.aedev.flow.data.local.LikedVideoInfo
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Debug builds only: checks the account library sync on a phone with Flow's real code, step by step. Anything a run
 * makes on the account is private and deleted again before it ends.
 */
internal class LibrarySyncProbe(
    private val accounts: YouTubeAccounts,
    private val playlists: AccountPlaylists,
    private val library: YouTubeLibrary,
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

    /** Makes a private playlist the way YouTube Music ([music]) or the YouTube app would, so Flow has no record of it. */
    private suspend fun makeAsOfficialApp(
        title: String,
        music: Boolean,
        videoIds: List<String>,
    ): String? {
        val fields =
            buildJsonObject {
                put("title", title)
                put("privacyStatus", "PRIVATE")
                if (videoIds.isNotEmpty()) putJsonArray("videoIds") { videoIds.forEach { add(it) } }
            }
        val result =
            if (music) {
                accounts.call("playlist/create", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            } else {
                accounts.call("playlist/create", fields, CallPurpose.PERSONAL)
            }
        return (result as? SignedResult.Ok)?.body?.get("playlistId")?.stringOrNull()
    }

    /**
     * Playlists made in YouTube Music and in the YouTube app, one with an item and one empty of each, must each show in
     * exactly one of Flow's Library lists and stay there when the lists are read again: one holding something under
     * Music when made in YouTube Music, an empty one under Videos (nothing says which app made it). Then the two with an
     * item are emptied, and each must stay where it was.
     */
    suspend fun kindsRun(
        songId: String,
        videoId: String,
    ): String {
        val stamp = System.currentTimeMillis() % 100_000
        val made =
            listOf(
                KindCase("M", true, songId, expectMusic = true),
                KindCase("V", false, videoId, expectMusic = false),
                KindCase("M0", true, null, expectMusic = false),
                KindCase("V0", false, null, expectMusic = false),
            ).mapNotNull { case ->
                makeAsOfficialApp("Flow kind test ${case.label} $stamp", case.music, listOfNotNull(case.item))?.let {
                    it to
                        case
                }
            }
        step("create", made.size == 4, made.map { it.second.label })
        try {
            repeat(2) { round -> checkPlaced(made, if (round == 0) "first read" else "read again") }
            val filled = made.filter { it.second.item != null }
            val emptied = filled.count { (id, case) -> playlists.remove(id, setOf(case.item!!)) }
            step("empty M and V", emptied == filled.size, "emptied $emptied of ${filled.size}")
            delay(LIST_SETTLE_MS)
            checkPlaced(filled, "emptied") { lists -> filled.all { (id, _) -> lists[id]?.playlist?.videoCount == 0 } }
        } finally {
            val deleted = made.count { (id, _) -> playlists.delete(id) }
            step("delete", deleted == made.size, "deleted $deleted of ${made.size}")
        }
        return result()
    }

    private class KindCase(
        val label: String,
        val music: Boolean,
        val item: String?,
        val expectMusic: Boolean,
    )

    private suspend fun checkPlaced(
        made: List<Pair<String, KindCase>>,
        label: String,
        ready: (Map<String, AccountLibraryPlaylist>) -> Boolean = { true },
    ) {
        var placed: Map<String, Pair<Boolean, Boolean>> = emptyMap()
        for (attempt in 1..LIST_ATTEMPTS) {
            library.forgetPlaylists()
            val music = library.playlists(music = true).first()
            val videos = library.playlists(music = false).first()
            val musicIds = music.mapTo(HashSet()) { it.playlist.id }
            val videoIds = videos.mapTo(HashSet()) { it.playlist.id }
            placed = made.associate { (id, _) -> id to ((id in musicIds) to (id in videoIds)) }
            val listed = (music + videos).associateBy { it.playlist.id }
            if (placed.values.all { (inMusic, inVideos) -> inMusic || inVideos } && ready(listed)) break
            delay(LIST_WAIT_MS)
        }
        made.forEach { (id, case) ->
            val (inMusic, inVideos) = placed[id] ?: (false to false)
            step(
                "$label: ${case.label}",
                inMusic == case.expectMusic && inVideos == !case.expectMusic,
                "Music $inMusic, Videos $inVideos (expected ${if (case.expectMusic) "Music" else "Videos"} only)",
            )
        }
    }

    /**
     * Likes both ways with a video neither side likes: liked and then unliked as the official apps do, then as Flow does,
     * with a sync after each. Leaves the video unliked on both sides, as it began.
     */
    suspend fun likeSyncRun(
        videoId: String,
        sync: LikeSync,
        state: LikeSyncState,
        actions: YouTubeAccountActions,
        likes: LikedVideosRepository,
    ): String {
        val account = accounts.current?.accountKey ?: return result().also { step("account", false, "not signed in") }

        suspend fun onAccount() = readLiked().contains(videoId)

        suspend fun inFlow() = likes.getLikeState(videoId).first() == "LIKED"

        // A run already going (the app's own full read takes minutes) makes this one step aside, so it is tried until it ran.
        suspend fun syncNow(full: Boolean = false): String {
            val before = sync.lastRun
            withTimeoutOrNull(SYNC_TURN_MS) {
                while (true) {
                    sync.run(full)
                    if (sync.lastRun !== before) break
                    delay(SYNC_RETRY_MS)
                }
            }
            return sync.lastRun.toString()
        }

        if (onAccount() || inFlow()) {
            step("start", false, "already liked: on account ${onAccount()}, in Flow ${inFlow()}; pick another video")
            return result()
        }
        val target = buildJsonObject { putJsonObject("target") { put("videoId", videoId) } }
        try {
            accounts.call("like/like", target, CallPurpose.DEFAULT)
            delay(LIST_SETTLE_MS)
            val added = syncNow()
            step("liked in the official app shows in Flow", inFlow(), added)
            accounts.call("like/removelike", target, CallPurpose.DEFAULT)
            delay(LIST_SETTLE_MS)
            val once = syncNow()
            val keptOnce = inFlow()
            val twice = syncNow()
            step("unliked in the official app leaves Flow after two reads", keptOnce && !inFlow(), "$once / $twice")
            likes.likeVideo(LikedVideoInfo(videoId, "Flow like test", "", ""))
            actions.onVideoRated(videoId, VideoRating.LIKE)
            delay(SETTLE_MS * 2)
            val pushed = onAccount()
            val settled = syncNow()
            val pendingAfter = state.read(account)?.pending?.containsKey(videoId)
            step(
                "liked in Flow reaches the account",
                pushed && pendingAfter == false,
                "on account $pushed, pending $pendingAfter; $settled",
            )
            likes.removeLikeState(videoId)
            actions.onVideoRated(videoId, VideoRating.NONE)
            delay(SETTLE_MS * 2)
            val removed = !onAccount()
            val after = syncNow()
            step("unliked in Flow leaves the account and stays unliked", removed && !inFlow(), "gone from account $removed; $after")
            syncNow(full = true)
            step("a full read reaches the end of the likes", sync.lastRun?.complete == true, sync.lastRun.toString())
        } finally {
            if (onAccount()) accounts.call("like/removelike", target, CallPurpose.DEFAULT)
            if (inFlow()) likes.removeLikeState(videoId)
        }
        return result()
    }

    /**
     * An album saved as YouTube Music saves it shows in Flow's music Library, and taking it out from there unsaves it on
     * the account. Leaves the album unsaved, as it began.
     */
    suspend fun albumRun(browseId: String): String {
        val playlistId =
            YouTube
                .album(browseId)
                .getOrNull()
                ?.album
                ?.playlistId
        step("album", playlistId != null, "$browseId plays as $playlistId")
        if (playlistId == null) return result()
        library.forgetPlaylists()
        if (browseId in musicLibraryIds()) {
            step("start", false, "already in the library; pick another album")
            return result()
        }
        val target = buildJsonObject { putJsonObject("target") { put("playlistId", playlistId) } }
        try {
            accounts.call("like/like", target, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            delay(SETTLE_MS)
            library.forgetPlaylists()
            step("saved in YouTube Music shows in Flow's music Library", browseId in musicLibraryIds(), "")
            val removed = playlists.setInLibrary(browseId, saved = false)
            delay(SETTLE_MS)
            library.forgetPlaylists()
            val gone = browseId !in musicLibraryIds()
            step("taken out in Flow leaves the account's library", removed && gone, "accepted $removed, gone $gone")
        } finally {
            library.forgetPlaylists()
            if (browseId in musicLibraryIds()) {
                accounts.call("like/removelike", target, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
            }
        }
        return result()
    }

    /**
     * The account's YouTube Music library songs and artists as Flow reads them, and how many of Flow's follows of those
     * artists sit under Music once the follow sync ran. Reads, and the follow sync's own changes, only.
     */
    suspend fun musicLibraryRun(
        sync: SubscriptionSync,
        subscriptions: SubscriptionRepository,
        reader: SubscriptionImport,
    ): String {
        val body =
            (
                accounts.call(
                    "browse",
                    buildJsonObject { put("browseId", "FEmusic_liked_videos") },
                    CallPurpose.PERSONAL,
                    YouTubeClient.WEB_REMIX,
                    YouTubeAccounts.MUSIC_HOST,
                ) as? SignedResult.Ok
            )?.body
        val songs = body?.let(::parseLibrarySongs).orEmpty()
        step(
            "library songs",
            body != null,
            "${songs.size} on the first page, ${songs.count { it.removeToken != null }} with a remove token; first: " +
                songs.take(3).map { "${it.video.title} / ${it.video.channelName} / ${it.video.duration}s" },
        )
        val listed =
            withTimeoutOrNull(READ_WAIT_MS) { library.read(AccountList.LIBRARY_SONGS).first { it.videos.isNotEmpty() } }
                ?: AccountListRead()
        step(
            "Songs card list",
            listed.videos.size >= songs.size && songs.isNotEmpty(),
            "${listed.videos.size} read, more ${listed.hasMore}",
        )
        val channels = (reader.read() as? ChannelsRead.Complete)?.channels
        val artists = channels.orEmpty().filter { it.isMusic }.mapTo(HashSet()) { it.id }
        step("artist channels among follows", channels != null, "${artists.size} of ${channels?.size} followed channels are artists")
        sync.run()
        val follows = subscriptions.getAllSubscriptions().first()
        val artistFollows = follows.filter { it.channelId in artists }
        step(
            "followed artists under Music",
            artistFollows.all { it.isMusic },
            "${artistFollows.size} followed artists, ${artistFollows.count { it.isMusic }} under Music; " +
                "Music subs ${follows.count { it.isMusic }} of ${follows.size}",
        )
        return result()
    }

    /**
     * A playlist changed in the official app shows the change in Flow after Flow comes back to the front, and one Flow
     * deletes stays out of the lists even when a read still holds it. Makes one private playlist and deletes it again.
     */
    suspend fun contentsRun(
        firstVideo: String,
        secondVideo: String,
        pages: YouTubePlaylistRepository,
        signer: AuthRequestSigner,
    ): String {
        val id = makeAsOfficialApp("Flow contents test ${System.currentTimeMillis() % 100_000}", music = false, listOf(firstVideo))
        step("create", id != null, id)
        if (id == null) return result()
        // A private playlist reads only when signed, which the library lists arrange once they hold it.
        accounts.current?.accountKey?.let { signer.rememberPlaylists(it, listOf(id)) }
        try {
            delay(SETTLE_MS)
            val before = pages.firstPage(id)?.videos?.map { it.id }
            step("Flow reads it", before == listOf(firstVideo), before)
            accounts.editPlaylist(id, secondVideo, saved = true)
            delay(SETTLE_MS)
            library.forgetAll()
            val after = pages.firstPage(id)?.videos?.map { it.id }
            step("added in the official app shows after coming back", after == listOf(firstVideo, secondVideo), after)
        } finally {
            val deleted = playlists.delete(id)
            val listed = library.playlists(music = false).first().any { it.playlist.id == id }
            step("deleted in Flow stays out of the list", deleted && !listed, "accepted $deleted, listed $listed")
        }
        return result()
    }

    /**
     * The account's YouTube history as Flow reads it carries a remove token for each watch, and with [videoId] (a watch
     * on the first page, made for the test) taking it out in Flow takes it out of the account's history too.
     */
    suspend fun historyRemoveRun(videoId: String?): String {
        if (!videoId.isNullOrBlank()) {
            library.forget(AccountList.HISTORY)
            val before =
                withTimeoutOrNull(READ_WAIT_MS) { library.read(AccountList.HISTORY).first { it.videos.isNotEmpty() } } ?: AccountListRead()
            if (before.videos.isEmpty() || before.videos.any { it.id == videoId }) {
                step("test video not in history yet", false, "pick a video you have not watched; history read ${before.videos.size}")
                return result()
            }
            val fields =
                buildJsonObject {
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                }
            val player = accounts.call("player", fields, CallPurpose.PERSONAL, YouTube.liveWebClient(YouTubeClient.WEB))
            val tracking = (player as? SignedResult.Ok)?.body?.let(WatchPings::tracking)
            step("test watch reported", tracking != null, videoId)
            if (tracking == null) return result()
            val cpn = WatchPings.cpn()
            WatchPings.playback(tracking.playbackUrl, cpn)?.let { accounts.ping(it, videoId) }
            WatchPings.watchtime(tracking.watchtimeUrl, cpn, WATCHED_S)?.let { accounts.ping(it, videoId) }
        }
        var read = AccountListRead()
        // A new watch takes from seconds to over a minute to show in the history.
        for (attempt in 1..HISTORY_ATTEMPTS) {
            if (!videoId.isNullOrBlank()) delay(HISTORY_WAIT_MS)
            library.forget(AccountList.HISTORY)
            read =
                withTimeoutOrNull(READ_WAIT_MS) { library.read(AccountList.HISTORY).first { it.videos.isNotEmpty() } } ?: AccountListRead()
            if (videoId.isNullOrBlank() || read.videos.any { it.id == videoId }) break
        }
        val withToken = read.videos.count { library.history.hasRemoveToken(it.id) }
        step("history read", read.videos.isNotEmpty(), "${read.videos.size} watches, $withToken with a remove token")
        step("every watch removable", withToken == read.videos.size, null)
        if (videoId.isNullOrBlank()) return result()
        step("test watch listed", read.videos.any { it.id == videoId }, "$videoId (if it shows later, remove it by hand)")
        library.remove(AccountList.HISTORY, setOf(videoId))
        var after = AccountListRead()
        for (attempt in 1..HISTORY_ATTEMPTS) {
            delay(HISTORY_WAIT_MS)
            library.forget(AccountList.HISTORY)
            after =
                withTimeoutOrNull(READ_WAIT_MS) { library.read(AccountList.HISTORY).first { it.videos.isNotEmpty() } } ?: AccountListRead()
            if (after.videos.none { it.id == videoId }) break
        }
        step("gone from the account's history", after.videos.none { it.id == videoId }, "${after.videos.size} watches now")
        return result()
    }

    /**
     * A Watch later add the network turned away goes once the queue drains: puts [videoId] in the queue as if offline,
     * drains it, checks Watch later holds it, then takes it out again.
     */
    suspend fun pendingRun(
        videoId: String,
        pending: PendingWrites,
    ): String {
        pending.add(PendingWrite(videoId, System.currentTimeMillis(), playlistId = WATCH_LATER, saved = true))
        val sent = pending.drain()
        step("queue drained", sent == 1, "sent $sent")
        try {
            var shown = false
            for (attempt in 1..HISTORY_ATTEMPTS) {
                library.forget(AccountList.WATCH_LATER)
                val read =
                    withTimeoutOrNull(PENDING_WAIT_MS) {
                        library.read(AccountList.WATCH_LATER).first { list -> list.videos.any { it.id == videoId } }
                    }
                shown = read != null
                if (shown) break
            }
            step("in Watch later", shown, null)
            step("queue empty after", pending.drain() == null, null)
        } finally {
            library.remove(AccountList.WATCH_LATER, setOf(videoId))
        }
        return result()
    }

    /** Which of YouTube Music's liked songs Flow's Liked music lacks, and why. Reads only. */
    suspend fun likedMusicRun(likes: LikedVideosRepository): String {
        val songs = mutableListOf<Video>()
        var page = YouTube.videoPlaylistPage("LM").getOrNull()
        songs += page?.videos.orEmpty()
        var next = page?.continuation
        var pages = 1
        while (next != null && pages < 100) {
            val more = YouTube.videoPlaylistPage("LM", next).getOrNull() ?: break
            songs += more.videos
            next = more.continuation
            pages++
        }
        step("liked music read", songs.isNotEmpty() && next == null, "${songs.size} songs in $pages pages")
        val liked = likes.getAllLikedVideos().first().associateBy { it.videoId }
        val missing = songs.filter { liked[it.id]?.isMusic != true }
        val asVideo = missing.filter { liked[it.id] != null }
        val disliked = likes.dislikedVideoIds().toSet()
        val notLiked = missing.filter { liked[it.id] == null }
        step(
            "every liked song is in Flow's Liked music",
            missing.isEmpty(),
            "missing ${missing.size}: ${asVideo.size} liked in Flow as videos, ${notLiked.count { it.id in disliked }} disliked in Flow, " +
                "${notLiked.count { it.id !in disliked }} not liked in Flow; e.g. " +
                missing.take(4).map { "${it.title} (${it.id})" },
        )
        return result()
    }

    private suspend fun musicLibraryIds(): Set<String> =
        library
            .playlists(music = true)
            .first()
            .mapTo(HashSet()) { it.playlist.id }

    private suspend fun readLiked(): Set<String> =
        YouTube
            .videoPlaylistPage("LL")
            .getOrNull()
            ?.videos
            ?.mapTo(HashSet()) { it.id }
            .orEmpty()

    private companion object {
        const val SYNC_TURN_MS = 10 * 60_000L
        const val SYNC_RETRY_MS = 3_000L
        const val READ_WAIT_MS = 30_000L
        const val WATCH_LATER = "WL"
        const val SETTLE_MS = 3_000L
        const val PENDING_WAIT_MS = 10_000L
        const val LIST_SETTLE_MS = 10_000L
        const val HISTORY_WAIT_MS = 15_000L
        const val HISTORY_ATTEMPTS = 6
        const val WATCHED_S = 10.0
        const val LIST_ATTEMPTS = 6
        const val LIST_WAIT_MS = 5_000L
    }
}
