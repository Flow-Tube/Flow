package io.github.aedev.flow.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * One in-flight lookup per key, run in [scope] rather than in the caller's, at most [maxParallel]
 * at a time. A caller that is cancelled, such as a card flung off screen, stops waiting while a
 * running lookup finishes and caches its answer, so coming back to the card does not fetch it again.
 * A lookup still queued for a slot when its last caller leaves is dropped instead (#2708): after a
 * long scroll, the cards on screen would otherwise wait behind every card that has gone.
 */
internal class SharedLookups<T>(
    private val scope: CoroutineScope,
    maxParallel: Int = Int.MAX_VALUE,
) {
    private class Shared<T> {
        lateinit var deferred: Deferred<T>
        var waiters = 0
        var started = false
    }

    private val permits = Semaphore(maxParallel)
    private val inFlight = HashMap<String, Shared<T>>()

    suspend fun await(
        key: String,
        lookup: suspend () -> T,
    ): T {
        val shared = join(key, lookup)
        try {
            return shared.deferred.await()
        } finally {
            leave(key, shared)
        }
    }

    private fun join(
        key: String,
        lookup: suspend () -> T,
    ): Shared<T> {
        val created =
            synchronized(inFlight) {
                inFlight[key]?.let { running ->
                    running.waiters++
                    return running
                }
                Shared<T>().also { shared ->
                    shared.waiters = 1
                    shared.deferred =
                        scope.async(start = CoroutineStart.LAZY) {
                            permits.withPermit {
                                if (!begin(key, shared)) throw CancellationException("no caller waits for $key")
                                lookup()
                            }
                        }
                    inFlight[key] = shared
                }
            }
        created.deferred.invokeOnCompletion { forget(key, created) }
        created.deferred.start()
        return created
    }

    private fun begin(
        key: String,
        shared: Shared<T>,
    ): Boolean =
        synchronized(inFlight) {
            if (inFlight[key] !== shared || shared.waiters == 0) return false
            shared.started = true
            true
        }

    private fun leave(
        key: String,
        shared: Shared<T>,
    ) {
        val drop =
            synchronized(inFlight) {
                shared.waiters--
                (shared.waiters == 0 && !shared.started).also { if (it) forget(key, shared) }
            }
        if (drop) shared.deferred.cancel()
    }

    private fun forget(
        key: String,
        shared: Shared<T>,
    ) {
        synchronized(inFlight) {
            if (inFlight[key] === shared) inFlight.remove(key)
        }
    }
}
