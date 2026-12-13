package io.github.aedev.flow.auth.probe

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.history.WatchPings
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.ChannelsRead
import io.github.aedev.flow.auth.sync.SubscriptionImport
import io.github.aedev.flow.auth.sync.SubscriptionSync
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.utils.cipher.CipherDeobfuscator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Debug builds only: runs Flow's own account code against the signed-in account and reports each step, for checking
 * the account sync on a phone. Writes only touch a private playlist the run makes and deletes again.
 */
internal class AccountSyncProbe(
    private val accounts: YouTubeAccounts,
    private val playlists: AccountPlaylists,
    private val library: AccountLibrary,
) {
    private val steps = mutableListOf<String>()

    private fun step(
        name: String,
        ok: Boolean,
        detail: Any?,
    ) {
        steps += """{"step":"$name","ok":$ok,"detail":${Json.encodeToString(detail.toString())}}"""
    }

    private suspend fun order(playlistId: String): List<String> {
        delay(SETTLE_MS)
        return YouTube
            .playlist(playlistId)
            .getOrNull()
            ?.songs
            ?.map { it.id }
            .orEmpty()
    }

    /** Make, add, reorder (up, to the end), rename, remove, judge in the Save sheets, delete: Flow's real calls. */
    suspend fun playlistRun(songs: List<String>): String {
        val title = "Flow sync test ${System.currentTimeMillis() % 100_000}"
        val id = playlists.create(title, "", music = true, videoIds = songs.take(3))
        step("create", id != null, id)
        if (id == null) return result()
        try {
            step("owns", playlists.owns(id), "library lists it as the account's own")
            val added = playlists.setSaved(id, songs[3], saved = true)
            val afterAdd = order(id)
            step("add", added && afterAdd == songs.take(4), afterAdd)
            val up = listOf(songs[3]) + songs.take(3)
            val movedUp = playlists.reorder(id, up)
            val afterUp = order(id)
            step("reorder up", movedUp && afterUp == up, afterUp)
            val toEnd = afterUp.drop(1) + afterUp.first()
            val movedEnd = playlists.reorder(id, toEnd)
            val afterEnd = order(id)
            step("reorder to end", movedEnd && afterEnd == toEnd, afterEnd)
            val renamed = playlists.edit(id, "$title renamed", "Made by a Flow test, safe to delete")
            delay(SETTLE_MS)
            val header =
                YouTube
                    .playlist(id)
                    .getOrNull()
                    ?.playlist
                    ?.title
            delay(SETTLE_MS * 3)
            val later =
                YouTube
                    .playlist(id)
                    .getOrNull()
                    ?.playlist
                    ?.title
            val webFields = buildJsonObject { put("browseId", "VL$id") }
            val web =
                (
                    accounts.call(
                        "browse",
                        webFields,
                        CallPurpose.PERSONAL,
                    ) as? SignedResult.Ok
                )?.body.toString().contains("$title renamed")
            step(
                "rename",
                renamed && (header == "$title renamed" || later == "$title renamed"),
                "accepted $renamed; YTM read $header, 6 s later $later; YouTube page has new name: $web",
            )
            val removed = playlists.remove(id, setOf(songs[0]))
            val afterRemove = order(id)
            step("remove", removed && songs[0] !in afterRemove, afterRemove)
            val musicSheet = playlists.choicesFor(songs[1], music = true)?.getOrNull().orEmpty()
            val videoSheet = playlists.choicesFor(songs[1], music = false)?.getOrNull().orEmpty()
            val inMusic = musicSheet.firstOrNull { it.id == id }
            step(
                "save sheets",
                inMusic?.containsVideo == true && videoSheet.none { it.id == id },
                "music sheet: ${musicSheet.map { it.title + if (it.thumbnailUrl.isBlank()) " (no cover)" else "" }}; " +
                    "video sheet: ${videoSheet.map { it.title }}",
            )
        } finally {
            val deleted = playlists.delete(id)
            delay(SETTLE_MS)
            val after = YouTube.playlist(id).getOrNull()
            step(
                "delete",
                deleted && (after == null || after.songs.isEmpty()),
                "accepted $deleted; read after: ${after?.playlist?.title} ${after?.songs?.size}",
            )
        }
        return result()
    }

    /** Liked videos read with Liked music: no liked song shows among the liked videos. Reads only. */
    suspend fun likesRun(): String {
        val songs = withTimeoutOrNull(WAIT_MS) { library.read(AccountList.LIKED_MUSIC).first { it.videos.isNotEmpty() } }
        val videos = withTimeoutOrNull(WAIT_MS) { library.read(AccountList.LIKED_VIDEOS).first { it.videos.isNotEmpty() } }
        val songIds = songs?.videos?.mapTo(HashSet()) { it.id }.orEmpty()
        val overlap = videos?.videos?.count { it.id in songIds } ?: -1
        step("liked music", songs != null, "read ${songs?.videos?.size}, total ${songs?.total}")
        step(
            "liked videos without songs",
            videos != null && overlap == 0,
            "read ${videos?.videos?.size}, total ${videos?.total}, songs among them $overlap",
        )
        return result()
    }

    /** Likes an already-liked song again through YouTube Music, which changes nothing, to check it is accepted. */
    suspend fun musicLikeRun(): String {
        val song = withTimeoutOrNull(WAIT_MS) { library.read(AccountList.LIKED_MUSIC).first { it.videos.isNotEmpty() } }?.videos?.first()
        if (song == null) {
            step("music like", false, "no liked song read")
            return result()
        }
        val fields = buildJsonObject { putJsonObject("target") { put("videoId", song.id) } }
        val result = accounts.call("like/like", fields, CallPurpose.DEFAULT, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
        step("music like (already liked)", result is SignedResult.Ok, "${song.title}: $result".take(200))
        return result()
    }

    /** One song's play reported as Flow reports it, then YouTube Music's history read back for it. */
    suspend fun historyRun(videoId: String): String {
        val sts = CipherDeobfuscator.ensureSignatureTimestamp()
        val fields =
            buildJsonObject {
                put("videoId", videoId)
                put("contentCheckOk", true)
                put("racyCheckOk", true)
                sts?.let { putJsonObject("playbackContext") { putJsonObject("contentPlaybackContext") { put("signatureTimestamp", it) } } }
            }
        val client = YouTube.liveWebClient(YouTubeClient.WEB_REMIX)
        val player = accounts.call("player", fields, CallPurpose.PERSONAL, client, YouTubeAccounts.MUSIC_HOST)
        val tracking = (player as? SignedResult.Ok)?.body?.let(WatchPings::tracking)
        step("player", tracking != null, "${client.clientVersion} ${tracking?.playbackUrl?.substringBefore('?')}")
        if (tracking == null) return result()
        val cpn = WatchPings.cpn()
        WatchPings.playback(tracking.playbackUrl, cpn, client)?.let { accounts.ping(it, videoId, music = true) }
        WatchPings.watchtime(tracking.watchtimeUrl, cpn, WATCHED_S, client)?.let { accounts.ping(it, videoId, music = true) }
        delay(HISTORY_WAIT_MS)
        val history = buildJsonObject { put("browseId", "FEmusic_history") }
        val body =
            (
                accounts.call(
                    "browse",
                    history,
                    CallPurpose.PERSONAL,
                    YouTubeClient.WEB_REMIX,
                    YouTubeAccounts.MUSIC_HOST,
                ) as? SignedResult.Ok
            )?.body
        val text = body.toString()
        val first = Regex("\"videoId\":\"([\\w-]{11})\"").find(text)?.groupValues?.get(1)
        step("music history", first == videoId, "first in YouTube Music history: $first")
        return result()
    }

    /** The artist page's own channel, which a follow goes to, next to its browse id. Reads only. */
    suspend fun artistRun(browseId: String): String {
        val artist = InnertubeMusicService.fetchArtistDetails(browseId)
        step(
            "artist channel",
            artist?.subscribeChannelId?.startsWith("UC") == true,
            "${artist?.name}: page ${artist?.channelId}, follow ${artist?.subscribeChannelId}",
        )
        return result()
    }

    /**
     * The follow sync as Flow runs it when it comes to the front: the account's follows next to Flow's before and after.
     * Adds and drops what the sync decides, as the app itself would.
     */
    suspend fun subscriptionsRun(
        sync: SubscriptionSync,
        reader: SubscriptionImport,
        subscriptions: SubscriptionRepository,
    ): String {
        val read = reader.read()
        val onAccount = (read as? ChannelsRead.Complete)?.channels?.mapTo(HashSet()) { it.id }
        step("account read", onAccount != null, "${read::class.simpleName} ${onAccount?.size}")
        if (onAccount == null) return result()
        val before = subscriptions.getAllSubscriptions().first().mapTo(HashSet()) { it.channelId }
        sync.run()
        val after = subscriptions.getAllSubscriptions().first().mapTo(HashSet()) { it.channelId }
        step(
            "flow follows",
            true,
            "before ${before.size}, after ${after.size}, added ${(after - before).size}, dropped ${(before - after).size}",
        )
        step("account follows all in Flow", (onAccount - after).isEmpty(), "missing ${(onAccount - after).take(5)}")
        return result()
    }

    private fun result(): String = steps.joinToString(",", "[", "]")

    private companion object {
        const val SETTLE_MS = 2_000L
        const val WAIT_MS = 30_000L
        const val HISTORY_WAIT_MS = 5_000L
        const val WATCHED_S = 30.0
    }
}
