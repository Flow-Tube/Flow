package io.github.aedev.flow.ui.screens.history

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.ContinueWatchingRule
import io.github.aedev.flow.data.local.WatchedThreshold
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class HistoryQueryTest {
    private val zone = ZoneId.of("Asia/Beirut")

    private fun query(
        filter: HistoryContentFilter = HistoryContentFilter.All,
        shortsEnabled: Boolean = true,
        year: Int? = null,
        search: String = "",
        sort: HistorySort = HistorySort.Newest,
        hideWatched: Boolean = false,
        threshold: WatchedThreshold = WatchedThreshold.ALMOST_FINISHED,
    ) = historyListQuery(filter, shortsEnabled, year, search, sort, hideWatched, threshold, zone)

    @Test
    fun `each chip reads the rows it used to keep`() {
        val any = WatchHistoryDao.ANY
        val flags =
            HistoryContentFilter.entries.associateWith { query(filter = it).let { q -> Triple(q.isMusic, q.isShort, q.isLocal) } }

        assertThat(flags[HistoryContentFilter.All]).isEqualTo(Triple(any, any, 0))
        assertThat(flags[HistoryContentFilter.Unfinished]).isEqualTo(Triple(0, 0, 0))
        assertThat(flags[HistoryContentFilter.Videos]).isEqualTo(Triple(0, 0, 0))
        assertThat(flags[HistoryContentFilter.Shorts]).isEqualTo(Triple(0, 1, 0))
        assertThat(flags[HistoryContentFilter.Music]).isEqualTo(Triple(1, any, 0))
        assertThat(flags[HistoryContentFilter.LocalVideos]).isEqualTo(Triple(0, any, 1))
        assertThat(flags[HistoryContentFilter.LocalMusic]).isEqualTo(Triple(1, any, 1))
    }

    @Test
    fun `Shorts turned off leaves them out of All and Music`() {
        assertThat(query(shortsEnabled = false).isShort).isEqualTo(0)
        assertThat(query(filter = HistoryContentFilter.Music, shortsEnabled = false).isShort).isEqualTo(0)
    }

    @Test
    fun `a year is its local calendar year`() {
        val q = query(year = 2025)

        assertThat(q.fromTimestamp).isEqualTo(ZonedDateTime.of(2025, 1, 1, 0, 0, 0, 0, zone).toInstant().toEpochMilli())
        assertThat(q.toTimestamp).isEqualTo(ZonedDateTime.of(2026, 1, 1, 0, 0, 0, 0, zone).toInstant().toEpochMilli())
        assertThat(query().fromTimestamp).isEqualTo(Long.MIN_VALUE)
        assertThat(query().toTimestamp).isEqualTo(Long.MAX_VALUE)
    }

    @Test
    fun `search is trimmed and its wildcards are escaped`() {
        assertThat(query(search = "  lo-fi  ").pattern).isEqualTo("%lo-fi%")
        assertThat(query(search = "100% real_one\\").pattern).isEqualTo("%100\\% real\\_one\\\\%")
        assertThat(query(search = "   ").pattern).isEmpty()
    }

    @Test
    fun `oldest first follows the sort`() {
        assertThat(query(sort = HistorySort.Oldest).oldestFirst).isTrue()
        assertThat(query().oldestFirst).isFalse()
    }

    @Test
    fun `only Unfinished reads the Continue watching rule, with the viewer's watched settings`() {
        HistoryContentFilter.entries.filter { it != HistoryContentFilter.Unfinished }.forEach {
            assertThat(query(filter = it, hideWatched = true).unfinished).isNull()
        }
        assertThat(query(filter = HistoryContentFilter.Unfinished).unfinished)
            .isEqualTo(ContinueWatchingRule.listedBounds(false, WatchedThreshold.ALMOST_FINISHED))
        assertThat(query(filter = HistoryContentFilter.Unfinished, hideWatched = true, threshold = WatchedThreshold.PERCENT_95).unfinished)
            .isEqualTo(ContinueWatchingRule.listedBounds(true, WatchedThreshold.PERCENT_95))
    }

    @Test
    fun `Unfinished leaves Shorts out even when they are on`() {
        assertThat(query(filter = HistoryContentFilter.Unfinished, shortsEnabled = true).isShort).isEqualTo(0)
    }
}
