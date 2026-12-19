package io.github.aedev.flow.data.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class AccountHistoryMergeTest {
    private fun entry(
        id: String,
        at: Long,
    ) = VideoHistoryEntry(videoId = id, position = 0, duration = 0, timestamp = at, title = id, thumbnailUrl = "")

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "",
            channelId = "",
            thumbnailUrl = "",
            duration = 60,
            viewCount = 0,
            uploadDate = "",
        )

    @Test
    fun `videos watched elsewhere sit between the ones Flow has, in YouTube's order`() {
        val local = listOf(entry("b", 5_000), entry("d", 1_000))
        val account = listOf("a", "b", "c", "d", "e").map(::video)

        val merged = withAccountHistory(local, account, nowMs = 9_000).sortedByDescending { it.timestamp }

        assertThat(merged.map { it.videoId }).containsExactly("a", "b", "c", "d", "e").inOrder()
        assertThat(merged.first { it.videoId == "a" }.timestamp).isGreaterThan(5_000)
    }

    @Test
    fun `with nothing shared the account's history starts now, newest first`() {
        val merged = withAccountHistory(emptyList(), listOf("a", "b").map(::video), nowMs = 9_000)

        assertThat(merged.sortedByDescending { it.timestamp }.map { it.videoId }).containsExactly("a", "b").inOrder()
        assertThat(merged.all { it.timestamp < 9_000 }).isTrue()
    }

    @Test
    fun `a video watched elsewhere shows how far the account is into it`() {
        val merged = withAccountHistory(emptyList(), listOf("a", "b").map(::video), nowMs = 9_000, positions = mapOf("a" to 30_000L))

        assertThat(merged.associate { it.videoId to it.progressPercentage }).containsExactly("a", 50f, "b", 0f)
    }

    @Test
    fun `without an account the history is Flow's own`() {
        val local = listOf(entry("b", 5_000))

        assertThat(withAccountHistory(local, emptyList(), nowMs = 9_000)).isSameInstanceAs(local)
    }
}
