package io.github.aedev.flow.player.buffer

/** How the media behind the playback position is kept. */
enum class BackBufferMode {
    /** Everything played stays while the memory budget allows; the oldest goes first when it does not. */
    DYNAMIC,

    /** A fixed number of seconds behind the playback position. */
    FIXED,
}

/** Which side of the window gives way when the memory budget is reached. */
enum class MemoryStrategy {
    /** Back media is reclaimed only to keep the forward buffer above twice the refill threshold. */
    PRIORITIZE_BACKWARD,

    /** Back media is reclaimed so the forward buffer can reach halfway between refill and target. */
    BALANCED,

    /** Back media is reclaimed whenever the forward buffer could not otherwise reach its full target. */
    PRIORITIZE_FORWARD,
}

/** A setting combination that cannot be honoured as stored; [RamBufferConfig.sanitized] resolves each one. */
enum class RamBufferIssue {
    /** The refill threshold leaves less than [RamBufferConfig.MIN_REFILL_GAP_SEC] below the forward target. */
    REFILL_TOO_CLOSE_TO_TARGET,

    /** A dynamic back buffer grows until memory runs out, so it needs RAM management to bound it. */
    DYNAMIC_NEEDS_RAM_MANAGEMENT,

    /** A manual memory target above the device's suggestion: it runs, but may crash Flow out of memory. */
    ALLOCATOR_ABOVE_SUGGESTED,

    /** A manual memory target past the heap's hard ceiling; the ceiling applies instead. */
    ALLOCATOR_ABOVE_CEILING,
}

/**
 * The user's RAM buffer settings for the video player, as stored. Times are seconds, sizes megabytes.
 * Every field is user-editable; [sanitized] brings any stored combination back into range.
 *
 * Off by default: until [enabled] is set the video player keeps its stock load control and its disk
 * cache, and nothing here is read.
 */
data class RamBufferConfig(
    val enabled: Boolean = false,
    val forwardEnabled: Boolean = true,
    val forwardTargetSec: Int = DEFAULT_FORWARD_TARGET_SEC,
    val refillEnabled: Boolean = true,
    val refillThresholdSec: Int = DEFAULT_REFILL_THRESHOLD_SEC,
    val backwardEnabled: Boolean = true,
    val backwardMode: BackBufferMode = BackBufferMode.DYNAMIC,
    val fixedBackwardSec: Int = DEFAULT_FIXED_BACKWARD_SEC,
    val donationEnabled: Boolean = true,
    val strategy: MemoryStrategy = MemoryStrategy.BALANCED,
    val reclaimUnderPressure: Boolean = true,
    val ramManagementEnabled: Boolean = true,
    val useSuggestedTarget: Boolean = true,
    val allocatorTargetMb: Int = DEFAULT_ALLOCATOR_TARGET_MB,
) {
    /** The combinations this config holds that are risky or that [RamBufferPolicy.plan] would change. */
    fun issues(heap: HeapBudget): Set<RamBufferIssue> =
        buildSet {
            if (forwardEnabled && refillEnabled && refillThresholdSec > forwardTargetSec - MIN_REFILL_GAP_SEC) {
                add(RamBufferIssue.REFILL_TOO_CLOSE_TO_TARGET)
            }
            if (backwardEnabled && backwardMode == BackBufferMode.DYNAMIC && !ramManagementEnabled) {
                add(RamBufferIssue.DYNAMIC_NEEDS_RAM_MANAGEMENT)
            }
            if (ramManagementEnabled && !useSuggestedTarget) {
                when {
                    allocatorTargetMb > heap.ceilingMb -> add(RamBufferIssue.ALLOCATOR_ABOVE_CEILING)
                    allocatorTargetMb > heap.suggestedMb -> add(RamBufferIssue.ALLOCATOR_ABOVE_SUGGESTED)
                }
            }
        }

    /** Every value inside its range and the refill threshold below the forward target. */
    fun sanitized(): RamBufferConfig {
        val forward = forwardTargetSec.coerceIn(FORWARD_TARGET_RANGE_SEC)
        return copy(
            forwardTargetSec = forward,
            refillThresholdSec = refillThresholdSec.coerceIn(REFILL_THRESHOLD_RANGE_SEC).coerceAtMost(forward - MIN_REFILL_GAP_SEC),
            fixedBackwardSec = fixedBackwardSec.coerceIn(FIXED_BACKWARD_RANGE_SEC),
            allocatorTargetMb = allocatorTargetMb.coerceIn(ALLOCATOR_TARGET_RANGE_MB),
        )
    }

    companion object {
        const val DEFAULT_FORWARD_TARGET_SEC = 180
        const val DEFAULT_REFILL_THRESHOLD_SEC = 20
        const val DEFAULT_FIXED_BACKWARD_SEC = 30

        /** The manual memory target's starting value; the default is the device's suggestion instead. */
        const val DEFAULT_ALLOCATOR_TARGET_MB = 300

        /** The refill threshold stays this far below the target, so a refill always has something to load. */
        const val MIN_REFILL_GAP_SEC = 10

        val FORWARD_TARGET_RANGE_SEC = 30..600
        val REFILL_THRESHOLD_RANGE_SEC = 5..120
        val FIXED_BACKWARD_RANGE_SEC = 5..600
        val ALLOCATOR_TARGET_RANGE_MB = 64..2048

        val DEFAULT = RamBufferConfig()
    }
}
