package io.github.aedev.flow.auth.library

import io.github.aedev.flow.auth.sync.WatchLaterSyncState
import io.github.aedev.flow.auth.sync.orEmpty
import io.github.aedev.flow.auth.sync.savedShortsKey
import io.github.aedev.flow.auth.sync.withArrivals
import io.github.aedev.flow.data.account.AccountList
import javax.inject.Inject
import javax.inject.Singleton

/** Remembers when videos came into the account's Watch later and Saved Shorts, as YouTube orders them without a date. */
@Singleton
class ListArrivals
    @Inject
    constructor(
        private val state: WatchLaterSyncState,
    ) {
        /** Notes what is new in [firstPage] of [list], newest first; when each video known to be new came in. */
        internal suspend fun noted(
            account: String,
            list: AccountList,
            firstPage: List<String>,
        ): Map<String, Long> {
            val key =
                when (list) {
                    AccountList.WATCH_LATER -> account
                    AccountList.SAVED_SHORTS -> savedShortsKey(account)
                    else -> return emptyMap()
                }
            val before = state.read(key).orEmpty()
            val after = before.withArrivals(firstPage, System.currentTimeMillis())
            if (after == before) return before.arrivedAt
            state.write(key) { it.orEmpty().copy(listed = after.listed, arrivedAt = after.arrivedAt) }
            return after.arrivedAt
        }
    }
