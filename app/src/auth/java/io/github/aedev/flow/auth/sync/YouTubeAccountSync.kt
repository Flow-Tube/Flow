package io.github.aedev.flow.auth.sync

import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.aedev.flow.data.account.AccountSync
import io.github.aedev.flow.di.ApplicationScope
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the account's likes, follows and Watch later again each time Flow comes to the front, at most every [EVERY_MS], so what
 * changed in YouTube's apps shows without the viewer asking, and sends the writes the network turned away on every
 * return to the front. Nothing starts while Flow is in the background.
 */
@Singleton
class YouTubeAccountSync
    @Inject
    constructor(
        private val likes: LikeSync,
        private val subscriptions: SubscriptionSync,
        private val watchLater: WatchLaterSync,
        private val pendingWrites: PendingWrites,
        @ApplicationScope private val scope: CoroutineScope,
    ) : AccountSync {
        private var lastRunMs = 0L
        private var started = false

        private val foreground =
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    if (started) scope.launch(PerformanceDispatcher.networkIO) { pendingWrites.drain() }
                    val now = SystemClock.elapsedRealtime()
                    if (lastRunMs != 0L && now - lastRunMs < EVERY_MS) return
                    lastRunMs = now
                    val wait = if (started) 0L else COLD_START_WAIT_MS
                    started = true
                    scope.launch(PerformanceDispatcher.networkIO) {
                        delay(wait)
                        if (wait > 0L) pendingWrites.drain()
                        likes.run()
                        watchLater.run()
                        subscriptions.run()
                        likes.runFullWhenDue()
                    }
                }
            }

        override fun install() {
            ProcessLifecycleOwner.get().lifecycle.addObserver(foreground)
        }

        private companion object {
            const val EVERY_MS = 10 * 60_000L

            /** The read is about a megabyte a page, so it waits for the first screen to load before it starts. */
            const val COLD_START_WAIT_MS = 10_000L
        }
    }
