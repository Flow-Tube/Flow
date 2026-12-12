package io.github.aedev.flow.player.buffer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RamBufferConfigTest {
    @Test
    fun `RAM buffering is off by default, with the dynamic sliding buffer ready`() {
        val defaults = RamBufferConfig.DEFAULT
        assertThat(defaults.enabled).isFalse()
        assertThat(defaults.backwardMode).isEqualTo(BackBufferMode.DYNAMIC)
        assertThat(defaults.forwardTargetSec).isEqualTo(180)
        assertThat(defaults.refillThresholdSec).isEqualTo(20)
        assertThat(defaults.useSuggestedTarget).isTrue()
        assertThat(defaults.donationEnabled).isTrue()
        assertThat(defaults.strategy).isEqualTo(MemoryStrategy.BALANCED)
    }

    @Test
    fun `sanitize keeps the refill threshold below the target and every value in range`() {
        val sane =
            RamBufferConfig(
                forwardTargetSec = 40,
                refillThresholdSec = 120,
                fixedBackwardSec = 1,
                allocatorTargetMb = 9_999,
            ).sanitized()
        assertThat(sane.refillThresholdSec).isEqualTo(30)
        assertThat(sane.fixedBackwardSec).isEqualTo(5)
        assertThat(sane.allocatorTargetMb).isEqualTo(2048)
    }

    @Test
    fun `incompatible combinations are reported`() {
        val heap = RamBufferPolicy.heapBudget(maxHeapBytes = 512L * MB, smallHeap = false)
        val issues =
            RamBufferConfig(refillThresholdSec = 100, forwardTargetSec = 105, ramManagementEnabled = false)
                .issues(heap)
        assertThat(issues).containsExactly(RamBufferIssue.REFILL_TOO_CLOSE_TO_TARGET, RamBufferIssue.DYNAMIC_NEEDS_RAM_MANAGEMENT)
    }

    @Test
    fun `a manual memory target above the suggestion warns, and past the ceiling is capped`() {
        // 512 MB heap: suggested 307 MB, ceiling 435 MB.
        val heap = RamBufferPolicy.heapBudget(maxHeapBytes = 512L * MB, smallHeap = false)
        assertThat(RamBufferConfig(useSuggestedTarget = false, allocatorTargetMb = 256).issues(heap)).isEmpty()
        assertThat(
            RamBufferConfig(useSuggestedTarget = false, allocatorTargetMb = 400).issues(heap),
        ).containsExactly(RamBufferIssue.ALLOCATOR_ABOVE_SUGGESTED)
        assertThat(
            RamBufferConfig(useSuggestedTarget = false, allocatorTargetMb = 1024).issues(heap),
        ).containsExactly(RamBufferIssue.ALLOCATOR_ABOVE_CEILING)
        // The suggestion itself is never a warning, whatever the manual value says.
        assertThat(RamBufferConfig(allocatorTargetMb = 2048).issues(heap)).isEmpty()
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
