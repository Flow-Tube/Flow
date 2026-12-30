package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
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
        private val pages: YouTubePlaylistRepository,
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
            val own = playlists.savedAt(PlaylistRepository.WATCH_LATER_ID)
            if (own.isEmpty()) return emptySet()
            val record = state.read(account)
            val held = HashMap<String, Boolean>()
            val top = pages.firstPage(WATCH_LATER_ID)
            val listed = top?.videos.orEmpty().mapTo(HashSet()) { it.id }
            val missing = missingFromTop(own, record, listed, isWholeList = listed.isNotEmpty() && top?.continuation == null)
            listed.filter { it in own }.associateWithTo(held) { true }
            for (videoId in watchLaterToAsk(own - listed, record, MAX_QUESTIONS, missing)) held[videoId] = ask(videoId) ?: break
            val now = System.currentTimeMillis()
            val plan = planWatchLaterSync(own, held, record, now)
            plan.remove.forEach { playlists.removeFromWatchLater(it) }
            val askedAt = record?.askedAt.orEmpty().filterKeys { it in own && it !in plan.remove } + held.keys.associateWith { now }
            state.write(account) { it.orEmpty().copy(seen = plan.seen, askedAt = askedAt - plan.remove) }
            return plan.remove
        }

        private suspend fun ask(videoId: String): Boolean? {
            val fields = buildJsonObject { putJsonArray("videoIds") { add(videoId) } }
            val result = accounts.call("playlist/get_add_to_playlist", fields, CallPurpose.PERSONAL)
            return (result as? SignedResult.Ok)?.body?.let(::watchLaterHeld)
        }

        private companion object {
            const val MAX_QUESTIONS = 12
            const val WATCH_LATER_ID = "WL"
        }
    }
