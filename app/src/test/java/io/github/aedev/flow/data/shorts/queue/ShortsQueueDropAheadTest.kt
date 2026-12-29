package io.github.aedev.flow.data.shorts.queue

import io.github.aedev.flow.data.model.ShortVideo
import io.github.aedev.flow.data.shorts.log.ShortsReelView
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShortsQueueDropAheadTest {
    private val loader =
        object : ShortsQueueLoader {
            override suspend fun initial() = ShortsQueuePage((0..9).map { ShortVideo(id = "$it", thumbnailUrl = "") })

            override suspend fun more(cursor: String?) = ShortsQueuePage(emptyList())
        }

    @Test
    fun `only reels past the prepared ones are dropped and the screen stays where it is`() =
        runBlocking {
            val queue = ShortsQueueController(loader)
            queue.loadInitial(null)
            queue.setCurrentIndex(3)

            assertEquals(ShortsQueueChange.ListOnly, queue.dropAhead(setOf("1", "3", "4", "5", "6", "8")))

            assertEquals(listOf("0", "1", "2", "3", "4", "5", "7", "9"), queue.items.value.map { it.id })
            assertEquals("3", queue.currentItem?.id)
            assertEquals(ShortsQueueChange.None, queue.dropAhead(setOf("1", "4", "gone")))
        }

    private fun view(
        positionMs: Long,
        lengthMs: Long = 60_000L,
        loops: Int = 0,
        finished: Boolean = false,
    ) = ShortsReelView(place = 0, lengthMs, positionMs, loops, finished, auto = false, speed = 1f)

    @Test
    fun `a skip is an early swipe, not a finished, replayed or half-watched reel`() {
        assertTrue(view(positionMs = 5_000L).skipped)
        assertFalse(view(positionMs = 16_000L).skipped)
        assertFalse(view(positionMs = 5_000L, lengthMs = 12_000L).skipped)
        assertFalse(view(positionMs = 500L, lengthMs = 12_000L, loops = 1).skipped)
        assertFalse(view(positionMs = 500L, lengthMs = 12_000L, finished = true).skipped)
    }
}
