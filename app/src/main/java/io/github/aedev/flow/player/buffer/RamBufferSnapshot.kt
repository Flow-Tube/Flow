package io.github.aedev.flow.player.buffer

import androidx.compose.runtime.Immutable

/**
 * The RAM buffer as the player last reported it. Positions are microseconds of the playing period.
 * Byte counts are read from the allocator when the snapshot is taken; the rest was recorded on the
 * playback thread at the player's last tick, so it is at most one tick old. [active] is false while
 * no video player runs in RAM buffering mode, and every other runtime value is then zero.
 */
@Immutable
data class RamBufferSnapshot(
    val active: Boolean,
    val playbackPositionUs: Long,
    val forwardUs: Long,
    val backwardUs: Long,
    val durationUs: Long?,
    val refilling: Boolean,
    val loadingRequested: Boolean,
    val memoryLimited: Boolean,
    val allocatorTargetBytes: Long,
    val allocatedBytes: Long,
    val pooledBytes: Long,
    val releasedToPoolBytes: Long,
    val reclaimSteps: Long,
    val pressure: MemoryPressure,
    val systemLowMemory: Boolean,
) {
    val retainedUs: Long get() = backwardUs + forwardUs
}
