package io.github.aedev.flow.platform.memory

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GcStatsTest {
    private val mb = 1024L * 1024L

    private fun stats(
        runs: Long? = 10,
        blocking: Long? = 1,
        allocated: Long? = 500 * mb,
        freed: Long? = 400 * mb,
    ) = GcStats(runs, blocking, allocated, freed)

    @Test
    fun `every counter ART reports is read`() {
        val values =
            mapOf(
                GcStats.RUNS to "42",
                GcStats.BLOCKING_RUNS to "3",
                GcStats.ALLOCATED_BYTES to "1048576000",
                GcStats.FREED_BYTES to " 524288000 ",
            )

        assertThat(GcStats.parse(values::get)).isEqualTo(GcStats(42, 3, 1_048_576_000, 524_288_000))
    }

    @Test
    fun `a missing, garbled, negative or throwing counter reads as unknown`() {
        val values = mapOf(GcStats.RUNS to "n/a", GcStats.BLOCKING_RUNS to "", GcStats.ALLOCATED_BYTES to "-1")
        val stat: (String) -> String? = { key -> if (key == GcStats.FREED_BYTES) error("unsupported") else values[key] }

        assertThat(GcStats.parse(stat)).isEqualTo(GcStats(null, null, null, null))
    }

    @Test
    fun `a window reports what the collector did since the last sample`() {
        val before = stats()
        val after = stats(runs = 13, blocking = 2, allocated = 552 * mb, freed = 449 * mb)

        assertThat(after.describeSince(before, windowMs = 5_020)).isEqualTo("gc 3 (blocking 1), alloc 52 MB, freed 49 MB in 5 s")
    }

    @Test
    fun `without an earlier sample it reports the totals since the process started`() {
        assertThat(
            stats().describeSince(previous = null, windowMs = 0),
        ).isEqualTo("gc 10 (blocking 1), alloc 500 MB, freed 400 MB since start")
    }

    @Test
    fun `a counter missing on either side is left out`() {
        val before = stats(blocking = null, freed = null)
        val after = stats(runs = 12, blocking = 4, allocated = null, freed = 410 * mb)

        assertThat(after.describeSince(before, windowMs = 30_000)).isEqualTo("gc 2 in 30 s")
    }

    @Test
    fun `a counter that went backwards is left out`() {
        val before = stats(runs = 20)

        assertThat(stats(runs = 5).describeSince(before, windowMs = 30_000)).isEqualTo("alloc 0 MB, freed 0 MB in 30 s")
    }

    @Test
    fun `a ROM that reports nothing adds nothing`() {
        val none = GcStats(null, null, null, null)

        assertThat(none.describeSince(previous = null, windowMs = 0)).isNull()
        assertThat(none.describeSince(stats(), windowMs = 5_000)).isNull()
    }
}
