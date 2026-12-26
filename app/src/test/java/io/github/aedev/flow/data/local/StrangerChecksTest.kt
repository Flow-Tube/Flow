package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The check for unannounced history writes scans the whole table. These pin that it no longer follows
 * every playback save, and that a write nobody announced is still caught: at once when it stands alone,
 * and within the limit when it lands beside an announced one.
 */
class StrangerChecksTest {
    private var now = 1_000_000L
    private val checks = StrangerChecks(maxUncheckedMs = 60_000L, nowMs = { now })
    private val save = HistoryChange.Rows(setOf("video"))

    /** A playback save: announced, and then the table settles. */
    private fun announcedWrite(): Boolean {
        checks.onAnnounced(save)
        return checks.onSettled()
    }

    @Test
    fun `the first settle after the rows were read is checked`() {
        assertThat(checks.onSettled()).isTrue()
    }

    @Test
    fun `a write nobody announced is checked at once`() {
        announcedWrite()

        assertThat(checks.onSettled()).isTrue()
    }

    @Test
    fun `an announced save is not followed by a scan`() {
        assertThat(announcedWrite()).isFalse()
    }

    @Test
    fun `an hour of ten second saves is checked about once a minute, not 360 times`() {
        var scans = 0
        repeat(360) {
            if (announcedWrite()) scans++
            now += 10_000L
        }

        assertThat(scans).isAtLeast(50)
        assertThat(scans).isAtMost(60)
    }

    @Test
    fun `saves are checked once the limit has gone by since the first one put off`() {
        assertThat(announcedWrite()).isFalse()
        now += 59_999L
        assertThat(announcedWrite()).isFalse()

        now += 1L

        assertThat(announcedWrite()).isTrue()
    }

    @Test
    fun `after a check the limit starts over`() {
        announcedWrite()
        now += 60_000L
        assertThat(announcedWrite()).isTrue()

        assertThat(announcedWrite()).isFalse()
        now += 59_999L
        assertThat(announcedWrite()).isFalse()
    }

    @Test
    fun `a stranger between two saves is checked without waiting for the limit`() {
        announcedWrite()
        now += 3_000L

        assertThat(checks.onSettled()).isTrue()
        assertThat(announcedWrite()).isFalse()
    }

    @Test
    fun `a check that was put off is made when the table goes quiet`() {
        announcedWrite()

        assertThat(checks.onQuiet()).isTrue()
        assertThat(checks.onQuiet()).isFalse()
    }

    @Test
    fun `a quiet table with nothing put off is left alone`() {
        assertThat(checks.onQuiet()).isFalse()

        checks.onSettled()

        assertThat(checks.onQuiet()).isFalse()
    }

    @Test
    fun `several announced writes before one settle count as explained`() {
        checks.onAnnounced(save)
        checks.onAnnounced(HistoryChange.Rows(setOf("other")))

        assertThat(checks.onSettled()).isFalse()
        assertThat(checks.onSettled()).isTrue()
    }

    @Test
    fun `an announcement does not excuse the settle after next`() {
        announcedWrite()

        assertThat(checks.onSettled()).isTrue()
        assertThat(checks.onSettled()).isTrue()
    }

    @Test
    fun `a bulk change owes no check, since it rereads every row`() {
        announcedWrite()

        checks.onAnnounced(HistoryChange.All)

        assertThat(checks.onQuiet()).isFalse()
    }

    @Test
    fun `the settle after a bulk change is still checked`() {
        checks.onAnnounced(HistoryChange.All)

        assertThat(checks.onSettled()).isTrue()
    }

    @Test
    fun `a settle that arrives before its announcement costs one scan and no more`() {
        assertThat(checks.onSettled()).isTrue()
        checks.onAnnounced(save)

        assertThat(checks.onSettled()).isFalse()
        assertThat(checks.onQuiet()).isTrue()
    }

    @Test
    fun `a clock that does not move never loses a check for good`() {
        repeat(100) { announcedWrite() }

        assertThat(checks.onQuiet()).isTrue()
    }
}
