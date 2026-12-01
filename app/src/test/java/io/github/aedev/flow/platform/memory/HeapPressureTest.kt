package io.github.aedev.flow.platform.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HeapPressureTest {
    private val mb = 1024L * 1024L

    @Test
    fun `a heap under 60 percent full writes nothing`() {
        assertThat(HeapPressure.isHigh(usedBytes = 76 * mb, maxBytes = 128 * mb)).isFalse()
    }

    @Test
    fun `a heap at or over 60 percent full is recorded`() {
        assertThat(HeapPressure.isHigh(usedBytes = 77 * mb, maxBytes = 128 * mb)).isTrue()
        assertThat(HeapPressure.isHigh(usedBytes = 125 * mb, maxBytes = 128 * mb)).isTrue()
    }

    @Test
    fun `an unknown max heap is never high`() {
        assertThat(HeapPressure.isHigh(usedBytes = 10 * mb, maxBytes = 0)).isFalse()
    }

    @Test
    fun `the breadcrumb names the heap and every holding`() {
        val text = HeapPressure.describe(100 * mb, 128 * mb, sortedMapOf("home" to 107, "watch" to 3))

        assertThat(text).isEqualTo("heap 100/128 MB, home 107, watch 3")
    }

    @Test
    fun `every holding fits in one breadcrumb`() {
        val holdings = sortedMapOf("home" to 1_250, "watch" to 3, "bufferMb" to 128, "musicLists" to 1_999, "innertube" to 4)

        val text = HeapPressure.describe(125 * mb, 128 * mb, holdings)

        assertThat(text).endsWith("innertube 4, musicLists 1999, watch 3")
        assertThat(text.length).isAtMost(BREADCRUMB_DETAIL_LIMIT)
    }

    private companion object {
        // FlowCrashHandler.recordPhase keeps this much of a breadcrumb's detail.
        const val BREADCRUMB_DETAIL_LIMIT = 240
    }

    @Test
    fun `a high heap is sampled every 5 s, otherwise every 30 s`() {
        assertThat(HeapPressure.nextSampleDelayMs(lastWasHigh = true)).isEqualTo(5_000L)
        assertThat(HeapPressure.nextSampleDelayMs(lastWasHigh = false)).isEqualTo(30_000L)
    }

    @Test
    fun `the crash report's holdings list every gauge`() {
        assertThat(HeapPressure.describeHoldings(sortedMapOf("sabrKb" to 512, "watch" to 1))).isEqualTo("sabrKb 512, watch 1")
    }
}
