package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PendingWritesPlanTest {
    private fun edit(
        videoId: String,
        saved: Boolean,
        atMs: Long = 0L,
    ) = PendingWrite(videoId, atMs, playlistId = "WL", saved = saved)

    private fun ping(
        videoId: String,
        atMs: Long = 0L,
    ) = PendingWrite(videoId, atMs, pingUrl = "https://s.youtube.com/api/stats/playback?docid=$videoId")

    @Test
    fun `only the latest choice for a song in a playlist waits, while every ping waits`() {
        val record =
            null
                .queued(edit("a", saved = true))
                .queued(ping("a"))
                .queued(ping("a"))
                .queued(edit("a", saved = false))

        assertThat(record.writes).containsExactly(ping("a"), ping("a"), edit("a", saved = false)).inOrder()
    }

    @Test
    fun `only the latest choice for a channel waits, next to the other channels' and the playlists'`() {
        fun follow(
            channelId: String,
            saved: Boolean,
        ) = PendingWrite(atMs = 0L, saved = saved, channelId = channelId)

        val record =
            null
                .queued(follow("UC1", saved = true))
                .queued(follow("UC2", saved = true))
                .queued(edit("a", saved = true))
                .queued(follow("UC1", saved = false))

        assertThat(record.writes)
            .containsExactly(follow("UC2", saved = true), edit("a", saved = true), follow("UC1", saved = false))
            .inOrder()
    }

    @Test
    fun `a drain drops what went or was refused, keeps what the network turned away and the untried`() {
        val record = PendingWritesRecord(listOf(edit("sent", true), edit("refused", true), edit("offline", true), edit("untried", true)))
        val tried = mapOf(edit("sent", true) to true, edit("refused", true) to false, edit("offline", true) to null)

        assertThat(record.afterDrain(tried, nowMs = 1_000L).writes).containsExactly(edit("offline", true), edit("untried", true)).inOrder()
    }

    @Test
    fun `a write left unsent for a week is dropped`() {
        val record = PendingWritesRecord(listOf(edit("old", true, atMs = 0L), edit("new", true, atMs = PENDING_WRITE_MAX_MS)))

        assertThat(
            record.afterDrain(emptyMap(), nowMs = PENDING_WRITE_MAX_MS).writes,
        ).containsExactly(edit("new", true, atMs = PENDING_WRITE_MAX_MS))
    }

    @Test
    fun `the queue keeps only the newest writes`() {
        val record = (1..PENDING_WRITES_MAX + 3).fold(null as PendingWritesRecord?) { r, i -> r.queued(ping("v$i")) }

        assertThat(record!!.writes).hasSize(PENDING_WRITES_MAX)
        assertThat(record.writes.first().videoId).isEqualTo("v4")
    }
}
