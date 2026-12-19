package io.github.aedev.flow.auth.probe

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.playlists.editPlaylist
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.ChannelsRead
import io.github.aedev.flow.auth.sync.Held
import io.github.aedev.flow.auth.sync.PendingWrite
import io.github.aedev.flow.auth.sync.PendingWrites
import io.github.aedev.flow.auth.sync.SubscriptionImport
import io.github.aedev.flow.auth.sync.WATCH_LATER_SETTLE_MS
import io.github.aedev.flow.auth.sync.WatchLaterSync
import io.github.aedev.flow.auth.sync.WatchLaterSyncState
import io.github.aedev.flow.auth.sync.YouTubeAccountActions
import io.github.aedev.flow.auth.sync.follow
import io.github.aedev.flow.auth.sync.watchLaterHeld
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.entity.PlaylistVideoCrossRef
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray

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

    private suspend fun held(vararg videoIds: String): Held? {
        val fields = buildJsonObject { putJsonArray("videoIds") { videoIds.forEach { add(it) } } }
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
        if (account == null || held(videoId) != Held.NONE || playlists.isInWatchLater(videoId)) {
            step("start", false, "signed in ${account != null}; the video must be in neither list")
            return result()
        }
        val others = playlists.watchLaterSavedAt().keys
        try {
            playlists.addToWatchLater(Video(videoId, "Sync check", "", "", "", duration = 0, viewCount = 0L, uploadDate = ""))
            val savedAt = System.currentTimeMillis() - 2 * WATCH_LATER_SETTLE_MS
            playlists.removeFromWatchLater(videoId)
            playlists.restorePlaylistVideos(
                listOf(PlaylistVideoCrossRef(PlaylistRepository.WATCH_LATER_ID, videoId, -savedAt, savedAt)),
            )
            accounts.editPlaylist(WATCH_LATER, videoId, saved = true)
            step("saved on YouTube", until { held(videoId) == Held.ALL }, held(videoId))
            others.firstOrNull { held(it) == Held.ALL }?.let { step("two at once", held(videoId, it) == Held.ALL, held(videoId, it)) }
            sync.run()
            step("kept while both hold it", playlists.isInWatchLater(videoId), "seen ${state.read(account)?.seen?.size}")
            accounts.editPlaylist(WATCH_LATER, videoId, saved = false)
            step("taken out on YouTube", until { held(videoId) == Held.NONE }, held(videoId))
            others.firstOrNull { held(it) == Held.ALL }?.let { step("one of two", held(videoId, it) == Held.SOME, held(videoId, it)) }
            val removed = sync.run()
            step("gone from Flow", removed == setOf(videoId) && !playlists.isInWatchLater(videoId), removed)
            step("the others stay", playlists.watchLaterSavedAt().keys == others, "${others.size} others")
        } finally {
            playlists.removeFromWatchLater(videoId)
            accounts.editPlaylist(WATCH_LATER, videoId, saved = false)
        }
        step("cleaned up", until { held(videoId) == Held.NONE }, held(videoId))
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

    private companion object {
        const val WATCH_LATER = "WL"
        const val ATTEMPTS = 12
        const val WAIT_MS = 5_000L
    }
}
