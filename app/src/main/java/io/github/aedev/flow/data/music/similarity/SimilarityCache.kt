package io.github.aedev.flow.data.music.similarity

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Answers kept for [ttlMs] by key, with one load per key in flight: a second caller waits for the
 * first one's answer instead of fetching again. A load that returns null is not kept, so a failure
 * is retried next time. Loads run in [scope], so one caller leaving does not cancel the others.
 */
internal class SimilarityCache<V : Any>(
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val ttlMs: Long = TTL_MS,
    private val capacity: Int = CAPACITY,
) {
    private class Entry<V>(
        val value: V,
        val atMs: Long,
    )

    private val lock = Mutex()
    private val entries =
        object : LinkedHashMap<String, Entry<V>>(capacity, LOAD_FACTOR, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry<V>>?): Boolean = size > capacity
        }
    private val inFlight = HashMap<String, Deferred<V?>>()

    suspend fun get(
        key: String,
        load: suspend () -> V?,
    ): V? {
        val pending =
            lock.withLock {
                entries[key]?.takeIf { clock() - it.atMs < ttlMs }?.let { return it.value }
                inFlight.getOrPut(key) {
                    scope.async {
                        val value =
                            try {
                                load()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        lock.withLock {
                            if (value != null) entries[key] = Entry(value, clock())
                            inFlight.remove(key)
                        }
                        value
                    }
                }
            }
        return pending.await()
    }

    private companion object {
        const val TTL_MS = 6 * 60 * 60 * 1000L
        const val CAPACITY = 64
        const val LOAD_FACTOR = 0.75f
    }
}
