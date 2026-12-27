package io.github.aedev.flow.auth.history

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.library.AccountHistory
import io.github.aedev.flow.auth.sync.WatchPageRating
import io.github.aedev.flow.data.account.AccountWatch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.JsonElement
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lets a video go on from where the viewer left it in YouTube's apps. [run] reads the newest page of the account's
 * history and keeps each video's place; starting a video then takes the later of that and Flow's own, as
 * [resumeOver] decides. The same page says whether the account's history is paused. The other way is [WatchHistoryReporter]'s. Flow's history itself is never written.
 */
@Singleton
class WatchProgressSync
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val state: WatchProgressState,
        private val rating: WatchPageRating,
        private val history: AccountHistory,
    ) : AccountWatch {
        private val running = Mutex()

        suspend fun run() {
            if (!running.tryLock()) return
            try {
                sync()
            } finally {
                running.unlock()
            }
        }

        private suspend fun sync() {
            val mirror = settings.mirrorActions.first()
            if (!mirror && !settings.reportHistory.first()) return
            accounts.ensureRestoring()
            accounts.awaitRestored()
            val account = accounts.current?.accountKey ?: return
            val page = history.read() ?: return
            val places = if (mirror) parseWatchProgress(page) else emptyMap()
            if (places.isEmpty()) return
            state.write(account) { it.after(places, System.currentTimeMillis()) }
        }

        override suspend fun resumePositionMs(
            videoId: String,
            ownPositionMs: Long,
            ownAtMs: Long?,
        ): Long? {
            val account = accounts.current?.accountKey ?: return null
            if (!settings.mirrorActions.first()) return null
            return state
                .read(account)
                ?.marks
                ?.get(videoId)
                ?.resumeOver(ownPositionMs, ownAtMs)
        }

        override suspend fun onWatchPage(
            videoId: String,
            page: JsonElement,
        ) = rating.onWatchPage(videoId, page)
    }
