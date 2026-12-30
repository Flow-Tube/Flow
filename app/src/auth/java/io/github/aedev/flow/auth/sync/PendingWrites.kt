package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.playlists.editPlaylist
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.models.YouTubeClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends the writes the network turned away, in the order they were made, when Flow starts or comes back to the front.
 * A drain stops at the first write the network turns away again, so an offline phone makes one attempt, not hundreds.
 */
@Singleton
class PendingWrites
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val state: PendingWritesState,
        private val follows: SubscriptionSyncState,
    ) {
        /** Keeps [write] for the signed-in account until the network takes it. */
        internal suspend fun add(write: PendingWrite) {
            val account = accounts.current?.accountKey ?: return
            state.add(account, write)
        }

        /** [write] reached the account, or was refused for good; a newer change to the same thing stays. */
        internal suspend fun done(write: PendingWrite) {
            val account = accounts.current?.accountKey ?: return
            state.write(account) { PendingWritesRecord(it?.writes.orEmpty() - write) }
        }

        /** Forgets the writes still waiting that match [undone]. */
        internal suspend fun withdraw(undone: (PendingWrite) -> Boolean) {
            val account = accounts.current?.accountKey ?: return
            state.write(account) { PendingWritesRecord(it?.writes.orEmpty().filterNot(undone)) }
        }

        private val draining = Mutex()

        /** The number of writes sent, or null when nothing waited or a drain is already going. */
        suspend fun drain(): Int? {
            if (!draining.tryLock()) return null
            try {
                return drainLocked()
            } finally {
                draining.unlock()
            }
        }

        private suspend fun drainLocked(): Int? {
            val account = accounts.current?.accountKey ?: return null
            val waiting = state.read(account)?.writes.orEmpty()
            if (waiting.isEmpty()) return null
            val tried = LinkedHashMap<PendingWrite, Boolean?>()
            for (write in waiting) {
                val outcome = send(write)
                tried[write] = outcome
                if (outcome == null) break
            }
            state.write(account) { it.afterDrain(tried, System.currentTimeMillis()) }
            return tried.values.count { it == true }
        }

        private suspend fun send(write: PendingWrite): Boolean? {
            write.playlistId?.let { return accounts.editPlaylist(it, write.videoId, write.saved) }
            write.channelId?.let { return sendFollow(it, write) }
            val url = write.pingUrl?.toHttpUrlOrNull() ?: return false
            return accounts.ping(url, write.videoId, write.music)
        }

        private suspend fun sendFollow(
            channelId: String,
            write: PendingWrite,
        ): Boolean? {
            val account = accounts.current?.accountKey
            val taken = accounts.follow(channelId, write.saved, write.music)
            if (taken == true && account != null) follows.sent(account, channelId, write.saved)
            return taken
        }
    }

/**
 * Follows [channelId] as the account, or drops the follow, through YouTube Music when [music]; false when YouTube
 * refused, null when the network did not get it there.
 */
internal suspend fun YouTubeAccounts.follow(
    channelId: String,
    subscribed: Boolean,
    music: Boolean,
): Boolean? {
    val endpoint = if (subscribed) "subscription/subscribe" else "subscription/unsubscribe"
    val fields = buildJsonObject { putJsonArray("channelIds") { add(channelId) } }
    val result =
        if (music) {
            call(endpoint, fields, CallPurpose.DEFAULT, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
        } else {
            call(endpoint, fields)
        }
    return when (result) {
        is SignedResult.Ok -> true
        is SignedResult.Failed -> if (result.status == null) null else false
        else -> false
    }
}
