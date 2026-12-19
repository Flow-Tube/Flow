package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.local.PlaylistRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Takes out of Flow's own Watch later what the viewer took out of the account's in YouTube's apps, as
 * [planWatchLaterSync] lays out. The rest of the account's list is shown beside Flow's own without being copied. Runs
 * only while the account page's sync switch is on.
 */
@Singleton
class WatchLaterSync
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val playlists: PlaylistRepository,
        private val state: WatchLaterSyncState,
    ) {
        private val running = Mutex()

        /** The videos taken out of Flow's list. */
        suspend fun run(): Set<String> {
            if (!running.tryLock()) return emptySet()
            try {
                return sync()
            } finally {
                running.unlock()
            }
        }

        private suspend fun sync(): Set<String> {
            if (!settings.mirrorActions.first()) return emptySet()
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return emptySet()
            val own = playlists.watchLaterSavedAt()
            if (own.isEmpty()) return emptySet()
            val record = state.read(account)
            val (known, unknown) = own.keys.partition { it in record?.seen.orEmpty() }
            val held = heldEach(known, MAX_QUESTIONS, ::ask) + heldEach(unknown, MAX_QUESTIONS, ::ask)
            val plan = planWatchLaterSync(own, held, record, System.currentTimeMillis())
            plan.remove.forEach { playlists.removeFromWatchLater(it) }
            state.write(account) { WatchLaterSyncRecord(plan.seen) }
            return plan.remove
        }

        private suspend fun ask(videoIds: List<String>): Held? {
            val fields = buildJsonObject { putJsonArray("videoIds") { videoIds.forEach { add(it) } } }
            val result = accounts.call("playlist/get_add_to_playlist", fields, CallPurpose.PERSONAL)
            return (result as? SignedResult.Ok)?.body?.let(::watchLaterHeld)
        }

        private companion object {
            const val MAX_QUESTIONS = 12
        }
    }
