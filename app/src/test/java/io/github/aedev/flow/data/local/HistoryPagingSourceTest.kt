package io.github.aedev.flow.data.local

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import kotlinx.coroutines.test.runTest
import org.junit.Test

class HistoryPagingSourceTest {
    private val newestFirst = compareByDescending<WatchHistoryEntity> { it.timestamp }.thenBy { it.videoId }

    /** Ten rows; b and c share a timestamp so ties go through the video id. */
    private val table =
        listOf(
            row("a", 100),
            row("b", 90),
            row("c", 90),
            row("d", 80),
            row("e", 70),
            row("f", 60),
            row("g", 50),
            row("h", 40),
            row("i", 30),
            row("j", 20),
        ).toMutableList()

    private val reader =
        HistoryPageReader { cursor, inclusive, older, limit ->
            val ordered = table.sortedWith(newestFirst)
            val position = { r: WatchHistoryEntity -> newestFirst.compare(r, row(cursor.videoId, cursor.timestamp)) }
            if (older) {
                ordered.filter { position(it) > 0 || (inclusive && position(it) == 0) }.take(limit)
            } else {
                ordered.filter { position(it) < 0 || (inclusive && position(it) == 0) }.asReversed().take(limit)
            }
        }

    private fun source(oldestFirst: Boolean = false) =
        HistoryPagingSource(
            oldestFirst = oldestFirst,
            reader = reader,
            cursorOf = { HistoryCursor(it.timestamp, it.videoId) },
            present = { it },
        )

    private suspend fun HistoryPagingSource<WatchHistoryEntity>.page(params: PagingSource.LoadParams<HistoryCursor>) =
        load(params) as PagingSource.LoadResult.Page

    @Test
    fun `newest first pages through every row once, ties by id`() =
        runTest {
            val source = source()
            val first = source.page(PagingSource.LoadParams.Refresh(null, 4, false))
            val second = source.page(PagingSource.LoadParams.Append(first.nextKey!!, 4, false))
            val last = source.page(PagingSource.LoadParams.Append(second.nextKey!!, 4, false))

            assertThat((first.data + second.data + last.data).map { it.videoId })
                .containsExactly("a", "b", "c", "d", "e", "f", "g", "h", "i", "j")
                .inOrder()
            assertThat(first.prevKey).isNull()
            assertThat(last.nextKey).isNull()
        }

    @Test
    fun `oldest first is the same rows the other way round`() =
        runTest {
            val source = source(oldestFirst = true)
            val first = source.page(PagingSource.LoadParams.Refresh(null, 6, false))
            val last = source.page(PagingSource.LoadParams.Append(first.nextKey!!, 6, false))

            assertThat((first.data + last.data).map { it.videoId })
                .containsExactly("j", "i", "h", "g", "f", "e", "d", "c", "b", "a")
                .inOrder()
            assertThat(last.nextKey).isNull()
        }

    @Test
    fun `a refresh at a row keeps it and prepends what was above`() =
        runTest {
            val source = source()
            val refreshed = source.page(PagingSource.LoadParams.Refresh(HistoryCursor(90, "c"), 3, false))
            val above = source.page(PagingSource.LoadParams.Prepend(refreshed.prevKey!!, 3, false))

            assertThat(refreshed.data.map { it.videoId }).containsExactly("c", "d", "e").inOrder()
            assertThat(above.data.map { it.videoId }).containsExactly("a", "b").inOrder()
            assertThat(above.prevKey).isNull()
        }

    @Test
    fun `a full prepend page asks for more above it`() =
        runTest {
            val source = source(oldestFirst = true)
            val refreshed = source.page(PagingSource.LoadParams.Refresh(HistoryCursor(60, "f"), 2, false))
            val above = source.page(PagingSource.LoadParams.Prepend(refreshed.prevKey!!, 2, false))

            assertThat(refreshed.data.map { it.videoId }).containsExactly("f", "e").inOrder()
            assertThat(above.data.map { it.videoId }).containsExactly("h", "g").inOrder()
            assertThat(above.prevKey).isEqualTo(HistoryCursor(40, "h"))
        }

    @Test
    fun `a row that moved to the top while paging is not read twice below`() =
        runTest {
            val source = source()
            val first = source.page(PagingSource.LoadParams.Refresh(null, 4, false))
            table.replaceAll { if (it.videoId == "f") row("f", 200) else it }
            val second = source.page(PagingSource.LoadParams.Append(first.nextKey!!, 4, false))

            assertThat(second.data.map { it.videoId }).containsExactly("e", "g", "h", "i").inOrder()
        }

    @Test
    fun `rows dropped by present still move the keys on`() =
        runTest {
            val source =
                HistoryPagingSource(
                    oldestFirst = false,
                    reader = reader,
                    cursorOf = { HistoryCursor(it.timestamp, it.videoId) },
                    present = { rows -> rows.filterNot { it.videoId == "d" } },
                )
            val first = source.page(PagingSource.LoadParams.Refresh(null, 4, false))

            assertThat(first.data.map { it.videoId }).containsExactly("a", "b", "c").inOrder()
            assertThat(first.nextKey).isEqualTo(HistoryCursor(80, "d"))
        }

    @Test
    fun `the refresh key sits half a load above the anchor`() {
        assertThat(source().getRefreshKey(stateAt(7))).isEqualTo(HistoryCursor(70, "e"))
    }

    @Test
    fun `a refresh near the top starts at the top, unless more rows wait above`() {
        assertThat(source().getRefreshKey(stateAt(2))).isNull()
        assertThat(source().getRefreshKey(stateAt(2, prevKey = HistoryCursor(100, "a")))).isEqualTo(HistoryCursor(100, "a"))
    }

    private fun stateAt(
        anchor: Int,
        prevKey: HistoryCursor? = null,
    ) = PagingState(
        pages = listOf(PagingSource.LoadResult.Page(table.sortedWith(newestFirst), prevKey = prevKey, nextKey = null)),
        anchorPosition = anchor,
        config = PagingConfig(pageSize = 2, initialLoadSize = 6, enablePlaceholders = false),
        leadingPlaceholderCount = 0,
    )

    private fun row(
        id: String,
        timestamp: Long,
    ) = WatchHistoryEntity(
        videoId = id,
        position = 0,
        duration = 0,
        timestamp = timestamp,
        title = id,
        thumbnailUrl = "",
        channelName = "",
        channelId = "",
        isMusic = false,
    )
}
