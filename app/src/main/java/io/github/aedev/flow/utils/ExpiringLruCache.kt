package io.github.aedev.flow.utils

import androidx.collection.LruCache
import java.util.concurrent.atomic.AtomicLong

/**
 * An LRU whose entries each carry their own lifetime. [fresh] answers only while an entry is in date and
 * drops it once it is not, so a caller deciding whether to fetch again sees the same lifetime the data has.
 * [heldWeight] sums [weigh] over every entry still held, kept as a running total so reading it costs nothing.
 */
class ExpiringLruCache<K : Any, V : Any>(
    capacity: Int,
    private val weigh: (V) -> Long = { 0L },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Entry<V>(
        val value: V,
        val expiresAtMs: Long,
        val weight: Long,
    )

    private val held = AtomicLong()

    @Volatile
    private var maxWeight = Long.MAX_VALUE

    private val entries =
        object : LruCache<K, Entry<V>>(capacity) {
            override fun entryRemoved(
                evicted: Boolean,
                key: K,
                oldValue: Entry<V>,
                newValue: Entry<V>?,
            ) {
                held.addAndGet(-oldValue.weight)
            }
        }

    fun put(
        key: K,
        value: V,
        ttlMs: Long,
    ) {
        val entry = Entry(value, now() + ttlMs, weigh(value))
        held.addAndGet(entry.weight)
        entries.put(key, entry)
        trimToWeight()
    }

    /** Drops the least recently used entries while more than [max] is held. The newest entry always stays. */
    fun limitWeight(max: Long) {
        maxWeight = max
        trimToWeight()
    }

    private fun trimToWeight() {
        while (held.get() > maxWeight && entries.size() > 1) {
            val eldest = entries.snapshot().keys.firstOrNull() ?: return
            entries.remove(eldest)
        }
    }

    /** [key]'s value while it is in date. */
    fun fresh(key: K): V? {
        val entry = entries[key] ?: return null
        if (now() < entry.expiresAtMs) return entry.value
        entries.remove(key)
        return null
    }

    /** [key]'s value at any age, for what does not go stale with it. */
    fun stored(key: K): V? = entries[key]?.value

    fun remove(key: K) {
        entries.remove(key)
    }

    fun clear() = entries.evictAll()

    fun size(): Int = entries.size()

    fun heldWeight(): Long = held.get()
}
