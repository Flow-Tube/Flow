package io.github.aedev.flow.data.recommendation.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.HISTORY_PAGE_SIZE
import io.github.aedev.flow.data.local.dao.WatchHistoryDao
import io.github.aedev.flow.data.local.entity.WatchHistoryEntity
import io.github.aedev.flow.data.music.PlaylistRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MusicBrainBackfillTest {
    private fun song(index: Int) =
        WatchHistoryEntity(
            videoId = "song%05d".format(index),
            position = 0L,
            duration = 0L,
            timestamp = 1_000_000L + index,
            title = "Song $index",
            thumbnailUrl = "",
            channelName = "Artist ${index % 50}",
            channelId = "",
            isMusic = true,
        )

    @Test
    fun `the replay reads only the newest rows it keeps`() =
        runTest {
            val newestFirst = compareByDescending<WatchHistoryEntity> { it.timestamp }.thenBy { it.videoId }
            val rows = (0 until 10_000).map(::song).sortedWith(newestFirst)
            val dao = mockk<WatchHistoryDao>()
            coEvery { dao.getHistoryPage(1, 0, any(), any(), any()) } answers {
                val before = thirdArg<Long>()
                val after = arg<String>(3)
                rows.filter { it.timestamp < before || (it.timestamp == before && it.videoId > after) }.take(arg(4))
            }
            val brain = MusicBrain()

            MusicBrainBackfill(dao, mockk<PlaylistRepository>(relaxed = true)).run(brain, nowMs = 2_000_000L)

            val pages = MusicBrainParams.BACKFILL_MAX_ROWS / HISTORY_PAGE_SIZE
            coVerify(exactly = pages) { dao.getHistoryPage(1, 0, any(), any(), any()) }
            assertThat(brain.totalPlays).isGreaterThan(0)
        }
}
