package io.github.aedev.flow.platform.memory

/**
 * ART's cumulative collector counters, as `Debug.getRuntimeStat` reports them without causing a collection.
 * A used heap counts garbage not yet collected, so it cannot tell a spike from held memory on its own: if a
 * window frees about what it allocated and the heap stays high, the memory is held; blocking runs mean the
 * heap ran out before a background collection could keep up. Any counter a ROM leaves out stays null.
 */
internal data class GcStats(
    val runs: Long?,
    val blockingRuns: Long?,
    val allocatedBytes: Long?,
    val freedBytes: Long?,
) {
    /** What happened since [previous], [windowMs] earlier, or the totals since the process started without one. */
    fun describeSince(
        previous: GcStats?,
        windowMs: Long,
    ): String? {
        val runs = change(runs, previous, GcStats::runs)
        val blocking = change(blockingRuns, previous, GcStats::blockingRuns)
        val allocatedMb = change(allocatedBytes, previous, GcStats::allocatedBytes)?.div(BYTES_PER_MB)
        val freedMb = change(freedBytes, previous, GcStats::freedBytes)?.div(BYTES_PER_MB)
        val parts =
            listOfNotNull(
                runs?.let { "gc $it" + (blocking?.let { count -> " (blocking $count)" } ?: "") },
                allocatedMb?.let { "alloc $it MB" },
                freedMb?.let { "freed $it MB" },
            )
        if (parts.isEmpty()) return null
        val window = if (previous == null) "since start" else "in ${(windowMs + MS_PER_SECOND / 2) / MS_PER_SECOND} s"
        return parts.joinToString(", ") + " " + window
    }

    private fun change(
        now: Long?,
        previous: GcStats?,
        field: (GcStats) -> Long?,
    ): Long? {
        if (previous == null) return now
        val before = field(previous) ?: return null
        return now?.minus(before)?.takeIf { it >= 0 }
    }

    companion object {
        const val RUNS = "art.gc.gc-count"
        const val BLOCKING_RUNS = "art.gc.blocking-gc-count"
        const val ALLOCATED_BYTES = "art.gc.bytes-allocated"
        const val FREED_BYTES = "art.gc.bytes-freed"
        private const val BYTES_PER_MB = 1024L * 1024L
        private const val MS_PER_SECOND = 1_000L

        fun parse(stat: (String) -> String?): GcStats {
            fun read(key: String): Long? =
                runCatching { stat(key) }
                    .getOrNull()
                    ?.trim()
                    ?.toLongOrNull()
                    ?.takeIf { it >= 0 }
            return GcStats(read(RUNS), read(BLOCKING_RUNS), read(ALLOCATED_BYTES), read(FREED_BYTES))
        }
    }
}
