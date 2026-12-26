package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import org.junit.Test

class QueueSavePlanTest {
    private fun track(id: String) = MusicTrack(videoId = id, title = id, artist = "Artist", thumbnailUrl = "t", duration = 200)

    private fun mark(
        queue: List<MusicTrack> = listOf(track("a"), track("b")),
        automix: List<MusicTrack> = listOf(track("m")),
        index: Int = 0,
        position: Long = 1_000L,
        trackId: String? = "a",
        shuffle: Boolean = false,
        repeat: Int = 0,
    ) = QueueSaveMark.of(queue, automix, index, position, trackId, shuffle, repeat)

    @Test
    fun `nothing known about the disk means everything is written`() {
        assertThat(planQueueSave(onDisk = null, current = mark())).isEqualTo(QueueSavePlan.FULL)
    }

    @Test
    fun `the same state again is not written`() {
        assertThat(planQueueSave(mark(), mark())).isEqualTo(QueueSavePlan.SKIP)
    }

    @Test
    fun `equal tracks in a new list count as the same tracks`() {
        val onDisk = mark(queue = listOf(track("a"), track("b")))
        val current = mark(queue = mutableListOf(track("a"), track("b")))

        assertThat(planQueueSave(onDisk, current)).isEqualTo(QueueSavePlan.SKIP)
    }

    @Test
    fun `each playback field alone asks for the playback keys only`() {
        val onDisk = mark()
        val moved =
            listOf(
                mark(position = 31_000L),
                mark(index = 1),
                mark(trackId = "b"),
                mark(trackId = null),
                mark(shuffle = true),
                mark(repeat = 2),
            )

        moved.forEach { assertThat(planQueueSave(onDisk, it)).isEqualTo(QueueSavePlan.PLAYBACK_ONLY) }
    }

    @Test
    fun `a changed queue is written in full`() {
        val onDisk = mark()
        val changed =
            listOf(
                mark(queue = listOf(track("a"), track("b"), track("c"))),
                mark(queue = listOf(track("a"))),
                mark(queue = listOf(track("b"), track("a"))),
                mark(queue = listOf(track("a"), track("b").copy(title = "renamed"))),
            )

        changed.forEach { assertThat(planQueueSave(onDisk, it)).isEqualTo(QueueSavePlan.FULL) }
    }

    @Test
    fun `changed automix is written in full`() {
        val onDisk = mark()

        assertThat(planQueueSave(onDisk, mark(automix = emptyList()))).isEqualTo(QueueSavePlan.FULL)
        assertThat(planQueueSave(onDisk, mark(automix = listOf(track("n"))))).isEqualTo(QueueSavePlan.FULL)
    }

    @Test
    fun `a list edited in place no longer matches what was written`() {
        val queue = mutableListOf(track("a"), track("b"))
        val onDisk = mark(queue = queue)

        queue[1] = track("c")

        assertThat(planQueueSave(onDisk, mark(queue = queue))).isEqualTo(QueueSavePlan.FULL)
    }

    @Test
    fun `a moved position with a changed queue is still a full write`() {
        val onDisk = mark()
        val current = mark(queue = listOf(track("z")), position = 99_000L, index = 0, trackId = "z")

        assertThat(planQueueSave(onDisk, current)).isEqualTo(QueueSavePlan.FULL)
    }
}
