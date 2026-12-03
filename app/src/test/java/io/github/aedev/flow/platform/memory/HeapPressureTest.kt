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
    fun `the collector's window follows the heap, before the holdings`() {
        val text = HeapPressure.describe(225 * mb, 256 * mb, sortedMapOf("coilMb" to 25), gc = "gc 3 (blocking 1) in 5 s")

        assertThat(text).isEqualTo("heap 225/256 MB, gc 3 (blocking 1) in 5 s, coilMb 25")
    }

    @Test
    fun `every holding and the collector's window fit in one breadcrumb`() {
        val holdings =
            sortedMapOf(
                "home" to 1_250,
                "watch" to 3,
                "bufferMb" to 128,
                "sabrKb" to 16_384,
                "progressRows" to 145_340,
                "musicLists" to 1_999,
                "innertube" to 4,
                "channelKb" to 12_345,
                "coilMb" to 102,
                "bufferTargetMb" to 128,
            )
        val gc = "gc 1234 (blocking 123), alloc 12345 MB, freed 12345 MB in 30 s"

        val text = HeapPressure.describe(1_023 * mb, 1_024 * mb, holdings, gc)

        assertThat(text).contains(gc)
        assertThat(text).endsWith("progressRows 145340, sabrKb 16384, watch 3")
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

    @Test
    fun `the crash report's holdings lead with the collector's window`() {
        val text = HeapPressure.describeHoldings(sortedMapOf("channelKb" to 96, "coilMb" to 25), gc = "gc 2 (blocking 2) in 1 s")

        assertThat(text).isEqualTo("gc 2 (blocking 2) in 1 s, channelKb 96, coilMb 25")
    }
}
