package io.github.aedev.flow.player.buffer

import io.github.aedev.flow.data.local.BufferDurations

/** Android's memory pressure as last reported to the app, and the share of the budget it leaves. */
enum class MemoryPressure(
    val budgetFactor: Double,
) {
    NORMAL(1.0),
    MODERATE(0.5),
    CRITICAL(0.25),
}

/**
 * [RamBufferConfig] resolved for one player: microseconds and bytes, with the device cap and the
 * classic buffer durations already applied. [backLimitUs] is [UNBOUNDED_US] for a dynamic back buffer.
 */
data class RamBufferPlan(
    val forwardTargetUs: Long,
    val refillThresholdUs: Long,
    val backLimitUs: Long,
    val memoryManaged: Boolean,
    val allocatorTargetBytes: Long,
    val donationEnabled: Boolean,
    val strategy: MemoryStrategy,
    val reclaimUnderPressure: Boolean,
) {
    companion object {
        const val UNBOUNDED_US = Long.MAX_VALUE
    }
}

/** The earliest position to keep, and whether memory, rather than the mode's limit, moved it. */
data class RetentionDecision(
    val retainFromUs: Long,
    val reclaimed: Boolean,
)

/**
 * How much buffered media this device's Java heap can take. Media3's allocator keeps every sample
 * in heap arrays, so the heap limit (raised by largeHeap), not the device's RAM, is what runs out.
 */
data class HeapBudget(
    val heapLimitBytes: Long,
    val suggestedBytes: Long,
    val ceilingBytes: Long,
) {
    val heapLimitMb: Int get() = (heapLimitBytes / BYTES_PER_MB).toInt()
    val suggestedMb: Int get() = (suggestedBytes / BYTES_PER_MB).toInt()
    val ceilingMb: Int get() = (ceilingBytes / BYTES_PER_MB).toInt()

    private companion object {
        const val BYTES_PER_MB = 1024L * 1024L
    }
}

/** What the load control answers, and the refill state it leaves behind for the next call. */
data class LoadDecision(
    val load: Boolean,
    val refilling: Boolean,
    val memoryLimited: Boolean,
)

/**
 * The RAM buffer's decisions as pure functions, so the hysteresis and the retention policy are
 * tested without a player. Positions and durations are microseconds of media time.
 */
object RamBufferPolicy {
    // The suggestion leaves the rest of the heap to images, the UI and decoders' Java side; the
    // ceiling is where an out-of-memory crash becomes likely rather than possible.
    private const val SUGGESTED_HEAP_SHARE = 0.6
    private const val SMALL_HEAP_SUGGESTED_SHARE = 0.25
    private const val CEILING_HEAP_SHARE = 0.85
    private const val SMALL_HEAP_CEILING_SHARE = 0.5

    /** Without donation the back buffer keeps its own half of the budget and the forward buffer the rest. */
    private const val BACK_SHARE_WITHOUT_DONATION = 0.5

    /** How much older media one reclaim step gives up; steps repeat each player tick until the budget fits. */
    const val RECLAIM_STEP_US = 1_000_000L

    private const val US_PER_SECOND = 1_000_000L
    private const val US_PER_MS = 1_000L
    private const val BYTES_PER_MB = 1024L * 1024L

    fun heapBudget(
        maxHeapBytes: Long,
        smallHeap: Boolean,
    ): HeapBudget =
        HeapBudget(
            heapLimitBytes = maxHeapBytes,
            suggestedBytes = (maxHeapBytes * if (smallHeap) SMALL_HEAP_SUGGESTED_SHARE else SUGGESTED_HEAP_SHARE).toLong(),
            ceilingBytes = (maxHeapBytes * if (smallHeap) SMALL_HEAP_CEILING_SHARE else CEILING_HEAP_SHARE).toLong(),
        )

    /**
     * @param classic the Buffer page's durations, which drive the window while forward management is off.
     * @param heap the suggestion used by default, and the ceiling a manual target is held under.
     * @param unmanagedTargetBytes the stock byte target used while RAM management is off.
     */
    fun plan(
        config: RamBufferConfig,
        classic: BufferDurations,
        heap: HeapBudget,
        unmanagedTargetBytes: Long,
    ): RamBufferPlan {
        val sane = config.sanitized()
        val targetUs = if (sane.forwardEnabled) sane.forwardTargetSec * US_PER_SECOND else classic.maxMs * US_PER_MS
        val thresholdUs =
            when {
                !sane.refillEnabled -> targetUs
                sane.forwardEnabled -> sane.refillThresholdSec * US_PER_SECOND
                else -> classic.minMs * US_PER_MS
            }
        val backLimitUs =
            when {
                !sane.backwardEnabled -> 0L
                sane.backwardMode == BackBufferMode.DYNAMIC && sane.ramManagementEnabled -> RamBufferPlan.UNBOUNDED_US
                else -> sane.fixedBackwardSec * US_PER_SECOND
            }
        return RamBufferPlan(
            forwardTargetUs = targetUs,
            refillThresholdUs = thresholdUs,
            backLimitUs = backLimitUs,
            memoryManaged = sane.ramManagementEnabled,
            allocatorTargetBytes =
                when {
                    !sane.ramManagementEnabled -> unmanagedTargetBytes
                    sane.useSuggestedTarget -> heap.suggestedBytes
                    else -> minOf(sane.allocatorTargetMb * BYTES_PER_MB, heap.ceilingBytes)
                },
            donationEnabled = sane.donationEnabled,
            strategy = sane.strategy,
            reclaimUnderPressure = sane.reclaimUnderPressure,
        )
    }

    /** The bytes media may hold right now: the allocator target, shrunk under memory pressure when allowed. */
    fun budgetBytes(
        plan: RamBufferPlan,
        pressure: MemoryPressure,
    ): Long =
        if (plan.memoryManaged && plan.reclaimUnderPressure) {
            (plan.allocatorTargetBytes * pressure.budgetFactor).toLong()
        } else {
            plan.allocatorTargetBytes
        }

    /**
     * The hysteresis behind `demuxer-hysteresis-secs`: once the forward buffer reaches its target,
     * loading pauses and stays paused until only the refill threshold is left, then loads back up to
     * the target in one run. A full memory budget pauses loading too, except below the threshold,
     * where playback continuity wins over the budget.
     */
    fun decideLoading(
        plan: RamBufferPlan,
        refilling: Boolean,
        forwardUs: Long,
        allocatedBytes: Long,
        playbackSpeed: Float,
        pressure: MemoryPressure,
    ): LoadDecision {
        val targetUs = mediaUs(plan.forwardTargetUs, playbackSpeed)
        val thresholdUs = mediaUs(plan.refillThresholdUs, playbackSpeed)
        val nowRefilling =
            when {
                forwardUs >= targetUs -> false
                forwardUs <= thresholdUs -> true
                else -> refilling
            }
        val overBudget = allocatedBytes >= budgetBytes(plan, pressure)
        val load = nowRefilling && (!overBudget || forwardUs < thresholdUs)
        return LoadDecision(load = load, refilling = nowRefilling, memoryLimited = nowRefilling && overBudget)
    }

    /**
     * Whether older media has to go to keep within the budget. With donation the back buffer gives
     * its memory to the forward buffer up to the [MemoryStrategy]'s reserve; without it the back
     * buffer is held to its own share. The bytes per second are measured from what is held now.
     */
    fun needsReclaim(
        plan: RamBufferPlan,
        allocatedBytes: Long,
        backUs: Long,
        forwardUs: Long,
        pressure: MemoryPressure,
    ): Boolean {
        if (!plan.memoryManaged || backUs <= 0) return false
        val budget = budgetBytes(plan, pressure)
        val retainedUs = backUs + forwardUs.coerceAtLeast(0)
        val bytesPerUs = allocatedBytes.toDouble() / retainedUs
        if (!plan.donationEnabled) return backUs * bytesPerUs > budget * BACK_SHARE_WITHOUT_DONATION
        val missingUs = (forwardReserveUs(plan) - forwardUs).coerceAtLeast(0)
        return allocatedBytes + missingUs * bytesPerUs > budget
    }

    /**
     * The earliest position to keep: the mode's limit first, then one [RECLAIM_STEP_US] more of the
     * oldest media whenever [needsReclaim] says the budget does not fit. Never past [playbackPositionUs].
     */
    fun retention(
        plan: RamBufferPlan,
        playbackPositionUs: Long,
        retainedStartUs: Long,
        forwardUs: Long,
        allocatedBytes: Long,
        pressure: MemoryPressure,
    ): RetentionDecision {
        val modeStartUs = if (plan.backLimitUs == RamBufferPlan.UNBOUNDED_US) Long.MIN_VALUE else playbackPositionUs - plan.backLimitUs
        val startUs = maxOf(retainedStartUs, modeStartUs).coerceAtMost(playbackPositionUs)
        val reclaim = needsReclaim(plan, allocatedBytes, playbackPositionUs - startUs, forwardUs, pressure)
        return if (reclaim) {
            RetentionDecision(minOf(startUs + RECLAIM_STEP_US, playbackPositionUs), reclaimed = true)
        } else {
            RetentionDecision(startUs, reclaimed = false)
        }
    }

    private fun forwardReserveUs(plan: RamBufferPlan): Long =
        when (plan.strategy) {
            MemoryStrategy.PRIORITIZE_FORWARD -> plan.forwardTargetUs
            MemoryStrategy.BALANCED -> (plan.forwardTargetUs + plan.refillThresholdUs) / 2
            MemoryStrategy.PRIORITIZE_BACKWARD -> minOf(plan.refillThresholdUs * 2, plan.forwardTargetUs)
        }

    /** Wall-clock buffer at [speed] is this much media, so a faster playback keeps the same seconds of runway. */
    private fun mediaUs(
        playoutUs: Long,
        speed: Float,
    ): Long = if (speed <= 1f) playoutUs else (playoutUs * speed.toDouble()).toLong()
}
