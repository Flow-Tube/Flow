package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.playlists.editPlaylist
import kotlinx.coroutines.sync.Mutex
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
    ) {
        /** Keeps [write] for the signed-in account until the network takes it. */
        internal suspend fun add(write: PendingWrite) {
            val account = accounts.current?.accountKey ?: return
            state.add(account, write)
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
            val url = write.pingUrl?.toHttpUrlOrNull() ?: return false
            return accounts.ping(url, write.videoId, write.music)
        }
    }
