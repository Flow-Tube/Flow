package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.dao.WatchProgress
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class WatchProgressStoreTest {
    private fun row(
        id: String,
        position: Long,
        duration: Long = 100L,
        timestamp: Long = 1L,
    ) = WatchProgress(videoId = id, position = position, duration = duration, timestamp = timestamp)

    private val history: ViewHistory = mockk(relaxed = true)

    private fun tableOf(vararg rows: WatchProgress) =
        WatchProgressTable().apply { applyRows(rows.mapTo(HashSet()) { it.videoId }, rows.toList()) }

    private fun pagesOf(vararg pages: List<WatchProgress>) {
        coEvery { history.forEachProgressPage(any()) } answers {
            val onPage = firstArg<(List<WatchProgress>) -> Unit>()
            pages.forEach(onPage)
        }
    }

    @Test
    fun `a save updates only its own row`() =
        runTest {
            val table = tableOf(row("a", 10), row("b", 20))
            coEvery { history.readProgressRows(setOf("a")) } returns listOf(row("a", 50))

            val changed = table.applyChange(HistoryChange.Rows(setOf("a")), history)

            assertThat(changed).isTrue()
            assertThat(table.snapshot()).containsExactly("a", row("a", 50), "b", row("b", 20))
            coVerify(exactly = 0) { history.forEachProgressPage(any()) }
        }

    @Test
    fun `a new video is added`() {
        val table = tableOf(row("a", 10))

        assertThat(table.applyRows(setOf("new"), listOf(row("new", 5)))).isTrue()
        assertThat(table.snapshot().keys).containsExactly("a", "new")
    }

    @Test
    fun `a row the database no longer holds is removed`() {
        val table = tableOf(row("a", 10), row("b", 20))

        assertThat(table.applyRows(setOf("a"), emptyList())).isTrue()
        assertThat(table.snapshot().keys).containsExactly("b")
    }

    @Test
    fun `rewriting a row with the same values reports no change`() {
        val table = tableOf(row("a", 10))

        assertThat(table.applyRows(setOf("a"), listOf(row("a", 10)))).isFalse()
        assertThat(table.applyRows(setOf("missing"), emptyList())).isFalse()
    }

    @Test
    fun `a bulk change reloads the whole table`() =
        runTest {
            val table = tableOf(row("a", 10))
            pagesOf(listOf(row("x", 1)), listOf(row("y", 2)))

            assertThat(table.applyChange(HistoryChange.All, history)).isTrue()
            assertThat(table.snapshot().keys).containsExactly("x", "y")
        }

    @Test
    fun `a reload builds the same table from pages as from one list`() =
        runTest {
            val rows = (1..25).map { row("v$it", position = it.toLong(), timestamp = 100L - it) }
            val table = WatchProgressTable()
            pagesOf(*rows.chunked(7).toTypedArray())

            table.reload(history)

            assertThat(table.snapshot()).isEqualTo(tableOf(*rows.toTypedArray()).snapshot())
        }

    @Test
    fun `a row repeated on a later page keeps its first copy`() =
        runTest {
            val table = WatchProgressTable()
            pagesOf(listOf(row("a", 50), row("b", 20)), listOf(row("a", 10)))

            table.reload(history)

            assertThat(table.snapshot()).containsExactly("a", row("a", 50), "b", row("b", 20))
        }

    @Test
    fun `a settled table that matches the database is not reread`() =
        runTest {
            val table = tableOf(row("a", 10), WatchProgress("s", 5, 30, 2, isShort = true))
            coEvery { history.progressFingerprint() } returns table.fingerprint()

            assertThat(table.applyChange(null, history)).isFalse()
            coVerify(exactly = 0) { history.forEachProgressPage(any()) }
        }

    @Test
    fun `a write that bypassed the history repository triggers a full reload`() =
        runTest {
            val table = tableOf(row("a", 10))
            val synced = tableOf(row("a", 10), row("from-sync", 70))
            coEvery { history.progressFingerprint() } returns synced.fingerprint()
            pagesOf(synced.snapshot().values.toList())

            assertThat(table.applyChange(null, history)).isTrue()
            assertThat(table.snapshot().keys).containsExactly("a", "from-sync")
        }

    @Test
    fun `the fingerprint notices a changed position, a new row and a changed flag`() {
        val base = tableOf(row("a", 10)).fingerprint()

        assertThat(tableOf(row("a", 11)).fingerprint()).isNotEqualTo(base)
        assertThat(tableOf(row("a", 10), row("b", 0, duration = 0, timestamp = 0)).fingerprint()).isNotEqualTo(base)
        assertThat(tableOf(WatchProgress("a", 10, 100, 1, isMusic = true)).fingerprint()).isNotEqualTo(base)
    }

    @Test
    fun `a snapshot does not change when the table moves on`() {
        val table = tableOf(row("a", 10))
        val before = table.snapshot()

        table.applyRows(setOf("a"), listOf(row("a", 90)))

        assertThat(before["a"]).isEqualTo(row("a", 10))
    }

    @Test
    fun `the table hands out its rows without a second copy until something changes`() {
        val table = tableOf(row("a", 10), row("b", 20))
        val held = table.snapshot()

        assertThat(table.snapshot()).isSameInstanceAs(held)
        table.applyRows(setOf("a"), listOf(row("a", 10)))
        assertThat(table.snapshot()).isSameInstanceAs(held)

        table.applyRows(setOf("a"), listOf(row("a", 30)))
        assertThat(table.snapshot()).isNotSameInstanceAs(held)
        assertThat(table.snapshot()).containsExactly("a", row("a", 30), "b", row("b", 20))
    }

    @Test
    fun `video progress is shared by every reader and leaves out music and device files`() =
        runTest {
            every { history.changes } returns emptyFlow()
            every { history.invalidations() } returns emptyFlow()
            pagesOf(listOf(row("v", 10), WatchProgress("m", 5, 30, 1, isMusic = true), WatchProgress("l", 5, 30, 1, isLocal = true)))
            val store = WatchProgressStore(history, backgroundScope)

            val first = store.videoProgress.first()
            val second = store.videoProgress.first()

            assertThat(first.map { it.videoId }).containsExactly("v")
            assertThat(second).isSameInstanceAs(first)
            coVerify(exactly = 1) { history.forEachProgressPage(any()) }
        }
}
