package io.github.aedev.flow.data.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.HistoryCursor
import io.github.aedev.flow.data.local.HistoryListQuery
import io.github.aedev.flow.data.local.HistoryPageReader
import io.github.aedev.flow.data.local.UnfinishedBounds
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class AccountHistoryPagesTest {
    private val everything = HistoryListQuery(isMusic = -1, isShort = -1, isLocal = 0)
    private val top = HistoryCursor(Long.MAX_VALUE, "")
    private val newestFirst = compareByDescending<WatchHistoryEntity> { it.timestamp }.thenBy { it.videoId }

    private fun reader(vararg rows: WatchHistoryEntity) =
        HistoryPageReader { cursor, inclusive, older, limit ->
            val ordered = rows.sortedWith(newestFirst)
            val place = { r: WatchHistoryEntity -> newestFirst.compare(r, row(cursor.videoId, cursor.timestamp)) }
            if (older) {
                ordered.filter { place(it) > 0 || (inclusive && place(it) == 0) }.take(limit)
            } else {
                ordered.filter { place(it) < 0 || (inclusive && place(it) == 0) }.asReversed().take(limit)
            }
        }

    private fun HistoryPageReader.with(
        account: AccountHistoryRows,
        query: HistoryListQuery = everything,
        inFlow: Map<String, Long> = emptyMap(),
        onNeedMore: () -> Unit = {},
    ) = withAccount(account, query, { ids -> inFlow.filterKeys { it in ids } }, onNeedMore)

    @Test
    fun `pages hold both histories in order, each row once`() =
        runTest {
            val pages = reader(row("a", 100), row("c", 80), row("e", 60)).with(AccountHistoryRows(listOf(row("b", 90), row("d", 70))))

            val first = pages.read(top, inclusive = false, older = true, limit = 2)
            val second = pages.read(first.last().cursor(), inclusive = false, older = true, limit = 2)
            val last = pages.read(second.last().cursor(), inclusive = false, older = true, limit = 2)

            assertThat((first + second + last).map { it.videoId }).containsExactly("a", "b", "c", "d", "e").inOrder()
        }

    @Test
    fun `the way back up reads the nearest rows first`() =
        runTest {
            val pages = reader(row("a", 100), row("c", 80)).with(AccountHistoryRows(listOf(row("b", 90), row("d", 70))))

            val newer = pages.read(HistoryCursor(70, "d"), inclusive = false, older = false, limit = 2)

            assertThat(newer.map { it.videoId }).containsExactly("c", "b").inOrder()
        }

    @Test
    fun `a row that reached Flow since is not listed twice`() =
        runTest {
            val pages = reader(row("b", 200), row("a", 100)).with(AccountHistoryRows(listOf(row("b", 90))), inFlow = mapOf("b" to 200L))

            assertThat(pages.read(top, inclusive = false, older = true, limit = 10).map { it.videoId }).containsExactly("b", "a").inOrder()
        }

    @Test
    fun `a video watched again elsewhere is listed once, at the later watch, and its page stays full`() =
        runTest {
            val pages =
                reader(row("b", 100), row("a", 90), row("c", 80))
                    .with(AccountHistoryRows(listOf(row("a", 200))), inFlow = mapOf("a" to 90L))

            val first = pages.read(top, inclusive = false, older = true, limit = 2)
            val second = pages.read(first.last().cursor(), inclusive = false, older = true, limit = 2)

            assertThat(first.map { it.videoId }).containsExactly("a", "b").inOrder()
            assertThat(second.map { it.videoId }).containsExactly("c")
        }

    @Test
    fun `rows Flow lists elsewhere do not cut a page short`() =
        runTest {
            val pages =
                reader(row("a", 100), row("b", 90), row("c", 80), row("d", 70))
                    .with(AccountHistoryRows(listOf(row("a", 300), row("b", 200))), inFlow = mapOf("a" to 100L, "b" to 90L))

            val page = pages.read(HistoryCursor(150, ""), inclusive = false, older = true, limit = 2)

            assertThat(page.map { it.videoId }).containsExactly("c", "d").inOrder()
        }

    @Test
    fun `a watch on a later day than Flow's takes that day, with Flow's own details`() {
        val day = LocalDate.of(2026, 12, 20)
        val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val now = start + 50_000
        val read = AccountListRead(videos = listOf(video("again"), video("same")), days = mapOf("again" to day, "same" to day))
        val again = VideoHistoryEntry("again", 0, 0, start - 1, "Flow's title", "")
        val same = VideoHistoryEntry("same", 0, 0, start + 1, "same", "")

        val rows = accountHistoryRows(listOf(again, same), read, now, ZoneOffset.UTC).rows

        assertThat(rows.map { it.videoId }).containsExactly("again")
        assertThat(rows.single().title).isEqualTo("Flow's title")
        assertThat(rows.single().timestamp).isAtLeast(start)
    }

    @Test
    fun `the account's rows follow the chips and the search`() =
        runTest {
            val rows =
                listOf(
                    row("song", 90).copy(isMusic = true),
                    row("half", 80).copy(title = "50% off_sale", duration = 100, position = 50),
                    row("done", 70).copy(duration = 100, position = 99),
                )

            suspend fun listed(query: HistoryListQuery) =
                reader().with(AccountHistoryRows(rows), query).read(top, inclusive = false, older = true, limit = 10).map { it.videoId }

            assertThat(listed(everything.copy(isMusic = 1))).containsExactly("song")
            assertThat(listed(everything.copy(pattern = "%50\\% OFF\\_%"))).containsExactly("half")
            assertThat(listed(everything.copy(isLocal = 1))).isEmpty()
            assertThat(listed(everything.copy(fromTimestamp = 75, toTimestamp = 85))).containsExactly("half")
            assertThat(listed(everything.copy(unfinished = UnfinishedBounds(3f, false, 90f, Long.MAX_VALUE)))).containsExactly("half")
        }

    @Test
    fun `only a page past the read part asks for more`() =
        runTest {
            var asked = 0
            val pages =
                reader(row("a", 100), row("b", 90), row("c", 20)).with(AccountHistoryRows(readTo = 50), onNeedMore = { asked++ })

            pages.read(top, inclusive = false, older = true, limit = 2)
            assertThat(asked).isEqualTo(0)
            pages.read(HistoryCursor(90, "b"), inclusive = false, older = true, limit = 1)
            assertThat(asked).isEqualTo(1)
        }

    @Test
    fun `videos Flow has are left out, and the last day read marks how far the account goes`() {
        val day = LocalDate.of(2026, 12, 20)
        val now =
            day
                .plusDays(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .toEpochMilli() + 1_000
        val read = AccountListRead(videos = listOf(video("x"), video("y")), hasMore = true, days = mapOf("x" to day, "y" to day))
        val shared = VideoHistoryEntry("x", 0, 0, now - 5_000_000, "x", "")

        val rows = accountHistoryRows(listOf(shared), read, now, ZoneOffset.UTC)

        assertThat(rows.ids).containsExactly("y")
        assertThat(rows.readTo).isEqualTo(now - 1_000)
        assertThat(accountHistoryRows(listOf(shared), read.copy(hasMore = false), now, ZoneOffset.UTC).readTo).isNull()
    }

    private fun WatchHistoryEntity.cursor() = HistoryCursor(timestamp, videoId)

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

    private fun video(id: String) =
        Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 0, viewCount = 0, uploadDate = "")
}
