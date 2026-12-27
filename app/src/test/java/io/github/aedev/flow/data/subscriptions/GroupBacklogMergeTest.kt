package io.github.aedev.flow.data.subscriptions

import androidx.paging.PagingSource
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class GroupBacklogMergeTest {
    private val day = 86_400_000L

    private fun video(
        id: String,
        channelId: String,
        ageDays: Long,
    ) = Video(
        id = id,
        title = id,
        channelName = channelId,
        channelId = channelId,
        thumbnailUrl = "",
        duration = 0,
        viewCount = 0L,
        uploadDate = "",
        timestamp = 10_000 * day - ageDays * day,
    )

    /** Each channel's Videos tab, newest first, two rows a page. */
    private val tabs =
        mapOf(
            "A" to listOf(video("a1", "A", 10), video("a2", "A", 70), video("a3", "A", 80), video("a4", "A", 200)),
            "B" to listOf(video("b1", "B", 65), video("b2", "B", 75), video("b3", "B", 90)),
            "C" to listOf(video("c1", "C", 5)),
        )
    private val reads = mutableListOf<String>()
    private val failing = mutableSetOf<String>()

    private suspend fun readPage(
        channelId: String,
        continuation: String?,
    ): Result<ChannelUploadsPage> {
        reads += "$channelId:${continuation ?: 0}"
        if (channelId in failing) return Result.failure(IOException("offline"))
        val start = continuation?.toInt() ?: 0
        val rows = tabs.getValue(channelId)
        val end = minOf(start + 2, rows.size)
        return Result.success(ChannelUploadsPage(rows.subList(start, end), continuation = end.takeIf { it < rows.size }?.toString()))
    }

    private fun backlog(knownIds: Set<String> = setOf("a1", "c1")) =
        GroupBacklog(
            channels =
                listOf(
                    BacklogChannel("A", floor = video("a1", "A", 10).timestamp),
                    BacklogChannel("B", floor = Long.MAX_VALUE),
                    BacklogChannel("C", floor = video("c1", "C", 5).timestamp),
                ),
            knownIds = knownIds,
        )

    private fun source(start: GroupBacklog = backlog()) = GroupBacklogPagingSource(start, ::readPage)

    private suspend fun GroupBacklogPagingSource.page(
        key: GroupBacklog?,
        size: Int,
    ) = load(
        if (key == null) PagingSource.LoadParams.Refresh(null, size, false) else PagingSource.LoadParams.Append(key, size, false),
    ) as PagingSource.LoadResult.Page

    @Test
    fun `older uploads come newest first across channels, without what the feed shows`() =
        runTest {
            val source = source()
            val pages = mutableListOf<PagingSource.LoadResult.Page<GroupBacklog, Video>>()
            var key: GroupBacklog? = null
            do {
                val page = source.page(key, size = 2)
                pages += page
                key = page.nextKey
            } while (key != null)

            assertThat(pages.flatMap { it.data }.map { it.id })
                .containsExactly("b1", "a2", "b2", "a3", "b3", "a4")
                .inOrder()
        }

    @Test
    fun `the first load reads every channel's first page, then one page at a time`() =
        runTest {
            val first = source().page(null, size = 2)

            assertThat(reads.take(3)).containsExactly("A:0", "B:0", "C:0")
            assertThat(first.data.map { it.id }).containsExactly("b1", "a2").inOrder()
        }

    @Test
    fun `a channel read out early does not hold the others back`() {
        val read =
            backlog()
                .withPage("A", ChannelUploadsPage(listOf(video("a1", "A", 10), video("a2", "A", 70)), continuation = "2"))
                .withPage("B", ChannelUploadsPage(listOf(video("b1", "B", 65)), continuation = null))
                .withPage("C", ChannelUploadsPage(listOf(video("c1", "C", 5)), continuation = null))

        val (released, rest) = read.release()

        assertThat(read.frontier).isEqualTo(video("a2", "A", 70).timestamp)
        assertThat(released.map { it.id }).containsExactly("b1", "a2").inOrder()
        assertThat(rest.nextToRead()?.channelId).isEqualTo("A")
    }

    @Test
    fun `rows on the same date are all released together`() {
        val read =
            backlog(knownIds = emptySet())
                .withPage("A", ChannelUploadsPage(listOf(video("a9", "A", 60)), continuation = "1"))
                .withPage("B", ChannelUploadsPage(listOf(video("b9", "B", 60)), continuation = "1"))
                .withPage("C", ChannelUploadsPage(emptyList(), continuation = null))

        assertThat(read.release().first.map { it.id }).containsExactly("a9", "b9")
    }

    @Test
    fun `a channel that cannot be read is skipped, and every one failing is an error`() =
        runTest {
            failing += "B"
            val partial = source().page(null, size = 10)
            assertThat(partial.data.map { it.id }).doesNotContain("b1")

            failing += setOf("A", "C")
            val failed = source().load(PagingSource.LoadParams.Refresh(null, 2, false))
            assertThat(failed).isInstanceOf(PagingSource.LoadResult.Error::class.java)
        }
}
