package io.github.aedev.flow.player.buffer

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.BufferDurations
import org.junit.Test

class RamBufferPolicyTest {
    private val classic = BufferDurations(minMs = 15_000, maxMs = 50_000, playbackMs = 1_000, rebufferMs = 2_000)
    private val heap = HeapBudget(heapLimitBytes = 512 * MB, suggestedBytes = 300 * MB, ceilingBytes = 435 * MB)
    private val plan = RamBufferPolicy.plan(RamBufferConfig.DEFAULT.copy(enabled = true), classic, heap, unmanagedTargetBytes = 32 * MB)

    private fun decide(
        forwardSec: Long,
        refilling: Boolean,
        allocated: Long = 0L,
        target: RamBufferPlan = plan,
    ) = RamBufferPolicy.decideLoading(target, refilling, forwardSec * US, allocated, 1f, MemoryPressure.NORMAL)

    @Test
    fun `the default plan is 180 s ahead, refill at 20 s, a dynamic back buffer and the suggested size`() {
        assertThat(plan.forwardTargetUs).isEqualTo(180 * US)
        assertThat(plan.refillThresholdUs).isEqualTo(20 * US)
        assertThat(plan.backLimitUs).isEqualTo(RamBufferPlan.UNBOUNDED_US)
        assertThat(plan.allocatorTargetBytes).isEqualTo(300 * MB)
    }

    @Test
    fun `loading fills to the target, pauses, and resumes only at the refill threshold`() {
        assertThat(decide(forwardSec = 0, refilling = true).load).isTrue()
        assertThat(decide(forwardSec = 179, refilling = true).load).isTrue()

        val full = decide(forwardSec = 180, refilling = true)
        assertThat(full.load).isFalse()
        assertThat(full.refilling).isFalse()

        // Draining from 180 s: no loading at 130, 50 or 30 s left.
        listOf(130L, 50L, 30L, 21L).forEach { assertThat(decide(it, refilling = false).load).isFalse() }

        val trigger = decide(forwardSec = 20, refilling = false)
        assertThat(trigger.load).isTrue()
        assertThat(trigger.refilling).isTrue()
        // Once triggered it keeps going through the middle of the window until the target is back.
        assertThat(decide(forwardSec = 100, refilling = true).load).isTrue()
    }

    @Test
    fun `refill off tops the buffer up continuously`() {
        val continuous = RamBufferPolicy.plan(RamBufferConfig(enabled = true, refillEnabled = false), classic, heap, 32 * MB)
        assertThat(decide(forwardSec = 170, refilling = false, target = continuous).load).isTrue()
    }

    @Test
    fun `a full memory budget pauses loading above the threshold but never below it`() {
        assertThat(decide(forwardSec = 60, refilling = true, allocated = 300 * MB).load).isFalse()
        assertThat(decide(forwardSec = 60, refilling = true, allocated = 300 * MB).memoryLimited).isTrue()
        assertThat(decide(forwardSec = 10, refilling = true, allocated = 300 * MB).load).isTrue()
    }

    @Test
    fun `forward management off uses the Buffer page's min and max`() {
        val off = RamBufferPolicy.plan(RamBufferConfig(enabled = true, forwardEnabled = false), classic, heap, 32 * MB)
        assertThat(off.forwardTargetUs).isEqualTo(50 * US)
        assertThat(off.refillThresholdUs).isEqualTo(15 * US)
    }

    @Test
    fun `a manual memory target is used as set, up to the ceiling`() {
        val manual =
            RamBufferPolicy.plan(
                RamBufferConfig(enabled = true, useSuggestedTarget = false, allocatorTargetMb = 400),
                classic,
                heap,
                32 * MB,
            )
        assertThat(manual.allocatorTargetBytes).isEqualTo(400 * MB)
        val tooMuch =
            RamBufferPolicy.plan(
                RamBufferConfig(enabled = true, useSuggestedTarget = false, allocatorTargetMb = 2048),
                classic,
                heap,
                32 * MB,
            )
        assertThat(tooMuch.allocatorTargetBytes).isEqualTo(435 * MB)
    }

    @Test
    fun `the suggestion is 60 percent of the heap, a quarter on a small heap`() {
        assertThat(RamBufferPolicy.heapBudget(1000L, smallHeap = false).suggestedBytes).isEqualTo(600L)
        assertThat(RamBufferPolicy.heapBudget(1000L, smallHeap = true).suggestedBytes).isEqualTo(250L)
        assertThat(RamBufferPolicy.heapBudget(1000L, smallHeap = false).ceilingBytes).isEqualTo(850L)
    }

    @Test
    fun `a dynamic back buffer keeps everything played while memory allows`() {
        // 160 s played, 20 s ahead, well under budget: the back edge stays at 0.
        val keep = RamBufferPolicy.retention(plan, 160 * US, 0L, 20 * US, allocatedBytes = 50 * MB, pressure = MemoryPressure.NORMAL)
        assertThat(keep.retainFromUs).isEqualTo(0L)
        assertThat(keep.reclaimed).isFalse()
    }

    @Test
    fun `the oldest media is reclaimed one step at a time when the refill would not fit`() {
        // 290 MB holds 320 s back + 20 s ahead; refilling to the balanced reserve would overrun 300 MB.
        val step = RamBufferPolicy.retention(plan, 320 * US, 0L, 20 * US, allocatedBytes = 290 * MB, pressure = MemoryPressure.NORMAL)
        assertThat(step.reclaimed).isTrue()
        assertThat(step.retainFromUs).isEqualTo(RamBufferPolicy.RECLAIM_STEP_US)
    }

    @Test
    fun `a fixed back buffer keeps only its seconds`() {
        val fixed =
            RamBufferPolicy.plan(
                RamBufferConfig(enabled = true, backwardMode = BackBufferMode.FIXED, fixedBackwardSec = 30),
                classic,
                heap,
                32 * MB,
            )
        val decision = RamBufferPolicy.retention(fixed, 160 * US, 0L, 20 * US, allocatedBytes = 10 * MB, pressure = MemoryPressure.NORMAL)
        assertThat(decision.retainFromUs).isEqualTo(130 * US)
    }

    @Test
    fun `back buffer off keeps nothing behind playback`() {
        val none = RamBufferPolicy.plan(RamBufferConfig(enabled = true, backwardEnabled = false), classic, heap, 32 * MB)
        assertThat(RamBufferPolicy.retention(none, 160 * US, 0L, 20 * US, 10 * MB, MemoryPressure.NORMAL).retainFromUs).isEqualTo(160 * US)
    }

    @Test
    fun `memory pressure shrinks the budget`() {
        assertThat(RamBufferPolicy.budgetBytes(plan, MemoryPressure.CRITICAL)).isEqualTo(75 * MB)
        val relaxed = plan.copy(reclaimUnderPressure = false)
        assertThat(RamBufferPolicy.budgetBytes(relaxed, MemoryPressure.CRITICAL)).isEqualTo(300 * MB)
    }

    @Test
    fun `without donation the back buffer is held to half the budget`() {
        val separate = plan.copy(donationEnabled = false)
        assertThat(RamBufferPolicy.needsReclaim(separate, 200 * MB, backUs = 160 * US, forwardUs = 40 * US, MemoryPressure.NORMAL)).isTrue()
        assertThat(
            RamBufferPolicy.needsReclaim(separate, 100 * MB, backUs = 100 * US, forwardUs = 100 * US, MemoryPressure.NORMAL),
        ).isFalse()
    }

    private companion object {
        const val US = 1_000_000L
        const val MB = 1024L * 1024L
    }
}
