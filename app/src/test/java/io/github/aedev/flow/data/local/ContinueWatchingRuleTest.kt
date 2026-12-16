package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/** #2844: History's Unfinished chip lists in SQL what [ContinueWatchingRule.isListed] lists on Home. */
class ContinueWatchingRuleTest {
    private fun listed(
        positionMs: Long,
        durationMs: Long,
        hideWatched: Boolean,
        threshold: WatchedThreshold = WatchedThreshold.ALMOST_FINISHED,
        isShort: Boolean = false,
    ) = ContinueWatchingRule.isListed(isShort, positionMs, durationMs, hideWatched, threshold)

    /** The Unfinished WHERE clause of `WatchHistoryDao.getHistoryList*`, as SQLite evaluates it. */
    private fun sqlListed(
        isShort: Boolean,
        position: Long,
        duration: Long,
        bounds: UnfinishedBounds,
    ): Boolean =
        !isShort &&
            duration > 0 &&
            position * 100 >= duration * bounds.startedPercent.toDouble() &&
            if (bounds.hideWatched) {
                !(position * 100 >= duration * bounds.finishedPercent.toDouble() && duration - position <= bounds.finishedRemainingMs)
            } else {
                position * 100 <= duration * bounds.finishedPercent.toDouble()
            }

    @Test
    fun `a video is listed from three percent until it is finished`() {
        assertThat(listed(0L, 600_000L, hideWatched = false)).isFalse()
        assertThat(listed(17_999L, 600_000L, hideWatched = false)).isFalse()
        assertThat(listed(18_000L, 600_000L, hideWatched = false)).isTrue()
        assertThat(listed(540_000L, 600_000L, hideWatched = false)).isTrue()
        assertThat(listed(540_001L, 600_000L, hideWatched = false)).isFalse()
    }

    @Test
    fun `with watched videos hidden a video is finished at the viewer's threshold`() {
        assertThat(listed(539_999L, 600_000L, hideWatched = true)).isTrue()
        assertThat(listed(540_000L, 600_000L, hideWatched = true)).isFalse()
        assertThat(listed(6_480_000L, 7_200_000L, hideWatched = true)).isTrue()
        assertThat(listed(7_140_000L, 7_200_000L, hideWatched = true)).isFalse()
        assertThat(listed(26_999L, 30_000L, hideWatched = true)).isTrue()
        assertThat(listed(27_000L, 30_000L, hideWatched = true)).isFalse()
        assertThat(listed(569_999L, 600_000L, hideWatched = true, threshold = WatchedThreshold.PERCENT_95)).isTrue()
        assertThat(listed(570_000L, 600_000L, hideWatched = true, threshold = WatchedThreshold.PERCENT_95)).isFalse()
        assertThat(listed(593_999L, 600_000L, hideWatched = true, threshold = WatchedThreshold.PERCENT_99)).isTrue()
        assertThat(listed(594_000L, 600_000L, hideWatched = true, threshold = WatchedThreshold.PERCENT_99)).isFalse()
    }

    @Test
    fun `Shorts, unknown lengths and imported rows are never listed`() {
        assertThat(listed(15_000L, 30_000L, hideWatched = false, isShort = true)).isFalse()
        assertThat(listed(5_000L, 0L, hideWatched = false)).isFalse()
        assertThat(listed(0L, 0L, hideWatched = true)).isFalse()
        assertThat(listed(-1L, 600_000L, hideWatched = true)).isFalse()
    }

    @Test
    fun `the SQL clause lists exactly the rows the rule lists`() {
        val durations =
            listOf(1L, 99L, 100L, 30_000L, 59_999L, 60_000L, 600_000L, 7_200_000L, 254_201L, 493_499L, 1_864_139L, 6_242_767L, 36_000_000L)
        val percents = listOf(3L, 90L, 95L, 99L, 100L)
        var checked = 0
        for (threshold in WatchedThreshold.entries) {
            for (hideWatched in listOf(false, true)) {
                val bounds = ContinueWatchingRule.listedBounds(hideWatched, threshold)
                for (duration in durations) {
                    val edges = percents.map { duration * it / 100 } + listOf(duration - 60_000L, duration - 60_001L, 0L, -1L)
                    for (edge in edges) {
                        for (position in edge - 3..edge + 3) {
                            for (isShort in listOf(false, true)) {
                                assertWithMessage("short=$isShort $position/$duration hide=$hideWatched $threshold")
                                    .that(sqlListed(isShort, position, duration, bounds))
                                    .isEqualTo(listed(position, duration, hideWatched, threshold, isShort))
                                checked++
                            }
                        }
                    }
                }
            }
        }
        assertThat(checked).isGreaterThan(10_000)
    }

    @Test
    fun `rows a float percentage misjudged by a millisecond agree with SQL`() {
        assertThat(WatchedThreshold.PERCENT_99.isWatched(488_564L, 493_499L)).isFalse()
        assertThat(WatchedThreshold.PERCENT_90.isWatched(1_677_725L, 1_864_139L)).isFalse()
        assertThat(ContinueWatchingRule.isStarted(false, 187_283L, 6_242_767L)).isFalse()
        assertThat(ContinueWatchingRule.isUnfinished(1_372_690L, 1_525_211L)).isFalse()
    }

    @Test
    fun `both History list queries carry the clause the mirror reads`() {
        val dao = File("src/main/java/io/github/aedev/flow/data/local/dao/WatchHistoryDao.kt").readText()
        val clause =
            """
            AND (NOT :unfinished OR (isShort = 0 AND duration > 0 AND position * 100 >= duration * :startedPercent
                AND CASE WHEN :hideWatched
                    THEN NOT (position * 100 >= duration * :finishedPercent AND duration - position <= :finishedRemainingMs)
                    ELSE position * 100 <= duration * :finishedPercent END))
            """.trimIndent().flattened()

        assertThat(Regex(Regex.escape(clause)).findAll(dao.flattened()).count()).isEqualTo(2)
    }

    private fun String.flattened() = lines().joinToString(" ", transform = String::trim)
}
