package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.repository.RemotePlaylistPage
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Takes out of Flow's own Saved Shorts what the viewer took out of the account's in YouTube's apps, by the same rules as
 * [WatchLaterSync], except that YouTube lists every saved Short, so one read answers for them all.
 */
@Singleton
class SavedShortsSync
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val playlists: PlaylistRepository,
        private val pages: YouTubePlaylistRepository,
        private val state: WatchLaterSyncState,
    ) {
        private val running = Mutex()

        /** The Shorts taken out of Flow's list. */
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
            val own = playlists.savedAt(PlaylistRepository.SAVED_SHORTS_ID)
            if (own.isEmpty()) return emptySet()
            val onAccount = savedShortIds(pages) ?: return emptySet()
            val key = savedShortsKey(account)
            val plan = planWatchLaterSync(own, own.keys.associateWith { it in onAccount }, state.read(key), System.currentTimeMillis())
            plan.remove.forEach { playlists.removeFromSavedShorts(it) }
            state.write(key) { it.orEmpty().copy(seen = plan.seen) }
            return plan.remove
        }
    }

private const val SAVED_SHORTS_ID = "YS"

/** Where the sync record of [account]'s Saved Shorts is kept, beside the one of its Watch later. */
internal fun savedShortsKey(account: String): String = "$account/$SAVED_SHORTS_ID"

/** Every Short the account has saved; null when YouTube could not be asked or the read may have missed some. */
internal suspend fun savedShortIds(pages: YouTubePlaylistRepository): Set<String>? {
    val first = pages.firstPage(SAVED_SHORTS_ID) ?: return null
    return pages.completeFrom(SAVED_SHORTS_ID, first)?.wholeIds()
}

/** An empty or short read counts as missing some: taking it at its word would empty Flow's own list. */
internal fun RemotePlaylistPage.wholeIds(): Set<String>? =
    videos.mapTo(HashSet()) { it.id }.takeIf { it.isNotEmpty() && it.size >= (videoCount ?: 0) }
