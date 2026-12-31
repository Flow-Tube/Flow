package io.github.aedev.flow.auth.sync

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.aedev.flow.auth.account.PremiumPlan
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.history.WatchProgressSync
import io.github.aedev.flow.auth.session.AccountSession
import io.github.aedev.flow.auth.session.activeSession
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountSync
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.utils.MusicPlayerUtils
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.cipher.CipherDeobfuscator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the account's likes, follows, Watch later and Saved Shorts again each time Flow comes to the front, at most every [EVERY_MS], so what
 * changed in YouTube's apps shows without the viewer asking. Every return to the front sends the writes the network
 * turned away, and one after [PROGRESS_EVERY_MS] reads where videos were left, so the next one opened goes on from there. Nothing starts while Flow is in the background.
 */
@Singleton
class YouTubeAccountSync
    @Inject
    constructor(
        private val likes: LikeSync,
        private val subscriptions: SubscriptionSync,
        private val bells: BellSync,
        private val follows: SubscriptionRepository,
        private val watchLater: WatchLaterSync,
        private val savedShorts: SavedShortsSync,
        private val pendingWrites: PendingWrites,
        private val progress: WatchProgressSync,
        private val premiumPlan: PremiumPlan,
        private val accounts: YouTubeAccounts,
        @ApplicationScope private val scope: CoroutineScope,
    ) : AccountSync {
        private var lastRunMs = 0L
        private var lastProgressMs = 0L
        private var started = false

        private val foreground =
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    if (started) scope.launch(PerformanceDispatcher.networkIO) { pendingWrites.drain() }
                    val now = SystemClock.elapsedRealtime()
                    if (started && now - lastProgressMs >= PROGRESS_EVERY_MS) {
                        lastProgressMs = now
                        scope.launch(PerformanceDispatcher.networkIO) { progress.run() }
                    }
                    if (lastRunMs != 0L && now - lastRunMs < EVERY_MS) {
                        scope.launch(PerformanceDispatcher.networkIO) {
                            likes.runWhenDue()
                            subscriptions.runShortListWhenDue()
                        }
                        return
                    }
                    lastRunMs = now
                    val wait = if (started) 0L else COLD_START_WAIT_MS
                    val coldStart = !started
                    if (coldStart) lastProgressMs = now
                    started = true
                    scope.launch(PerformanceDispatcher.networkIO) {
                        delay(wait)
                        if (coldStart && MusicPlayerUtils.mayAskAccount()) launch { CipherDeobfuscator.warmUp() }
                        if (wait > 0L) pendingWrites.drain()
                        if (coldStart) progress.run()
                        likes.run()
                        watchLater.run()
                        savedShorts.run()
                        subscriptions.run()
                        likes.runFullWhenDue()
                        premiumPlan.refreshWhenDue()
                    }
                }
            }

        override fun install() {
            premiumPlan.start()
            ProcessLifecycleOwner.get().lifecycle.addObserver(foreground)
            scope.launch(PerformanceDispatcher.networkIO) {
                accounts.state
                    .map { it.activeSession }
                    .distinctUntilChangedBy { it?.accountKey }
                    .filterNotNull()
                    .withIndex()
                    // The first is mostly the stored account, restored as Flow starts, which the start's own run covers.
                    .filter { (index, session) -> index > 0 || session.isNew() }
                    .collectLatest { runAfterSignIn() }
            }
            scope.launch(PerformanceDispatcher.networkIO) {
                follows.bellsTapped.collect { tap ->
                    if (!bells.onTap(tap)) {
                        // A channel just followed in Flow has to reach the account before its bell can be read there.
                        delay(NEW_FOLLOW_WAIT_MS)
                        subscriptions.run()
                    }
                }
            }
        }

        /** Follows go first: they are what a viewer checks after signing in, and the first read is what later ones compare with. */
        private suspend fun runAfterSignIn() {
            subscriptions.run()
            likes.run()
            likes.runFullWhenDue()
        }

        private fun AccountSession.isNew(): Boolean = System.currentTimeMillis() / 1_000 - createdAtEpochSeconds < JUST_SIGNED_IN_S

        override suspend fun refresh(lists: Set<AccountList>) =
            withContext(PerformanceDispatcher.networkIO) {
                if (AccountList.LIKED_VIDEOS in lists || AccountList.LIKED_MUSIC in lists) likes.run()
                if (AccountList.WATCH_LATER in lists) watchLater.run()
                if (AccountList.SAVED_SHORTS in lists) savedShorts.run()
            }

        override suspend fun refreshSubscriptions() = withContext(PerformanceDispatcher.networkIO) { subscriptions.run() }

        private companion object {
            const val JUST_SIGNED_IN_S = 60L
            const val EVERY_MS = 10 * 60_000L

            /** One page of history, about two megabytes before compression. */
            const val PROGRESS_EVERY_MS = 2 * 60_000L

            const val NEW_FOLLOW_WAIT_MS = 5_000L

            /** The read is about a megabyte a page, so it waits for the first screen to load before it starts. */
            const val COLD_START_WAIT_MS = 10_000L
        }
    }
