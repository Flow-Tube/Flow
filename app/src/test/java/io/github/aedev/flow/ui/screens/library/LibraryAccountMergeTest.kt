package io.github.aedev.flow.ui.screens.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.local.VideoHistoryEntry
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class LibraryAccountMergeTest {
    private fun video(id: String) =
        Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 60, viewCount = 0, uploadDate = "")

    private fun entry(
        id: String,
        at: Long,
    ) = VideoHistoryEntry(videoId = id, position = 0, duration = 0, timestamp = at, title = id, thumbnailUrl = "")

    @Test
    fun `the count holds the account videos not read yet`() {
        val list = mergedVideos(listOf(video("a")), AccountListRead(listOf(video("a"), video("b")), total = 401, hasMore = true))

        assertThat(list.items.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(list.count).isEqualTo(401)
    }

    @Test
    fun `without an account the list and its count are Flow's own`() {
        val list = mergedVideos(listOf(video("a"), video("b")), AccountListRead())

        assertThat(list.items.map { it.id }).containsExactly("a", "b").inOrder()
        assertThat(list.count).isEqualTo(2)
    }

    @Test
    fun `history without account entries is left exactly as it was`() {
        val recent = listOf(entry("b", 1_000), entry("a", 5_000))

        assertThat(mergedRecentHistory(recent, AccountListRead(), limit = 10, nowMs = 9_000)).isSameInstanceAs(recent)
    }

    @Test
    fun `account history joins the recent shelf newest first and keeps its limit`() {
        val recent = listOf(entry("a", 5_000), entry("b", 1_000))

        val merged = mergedRecentHistory(recent, AccountListRead(listOf(video("x"), video("a"))), limit = 2, nowMs = 9_000)

        assertThat(merged.map { it.videoId }).containsExactly("x", "a").inOrder()
    }
}
