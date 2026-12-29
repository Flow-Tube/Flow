package io.github.aedev.flow.auth.library

import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.model.Video
import org.junit.Assert.assertEquals
import org.junit.Test

class LikedVideosWithoutMusicTest {
    private fun video(id: String) =
        Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 0, viewCount = 0, uploadDate = "")

    @Test
    fun `liked videos leave out the liked songs YouTube files there too, and count without them`() {
        val liked = AccountListRead(videos = listOf(video("v1"), video("s1"), video("v2"), video("s2")), total = 5000, hasMore = true)
        val songs = AccountListRead(videos = listOf(video("s1"), video("s2")), total = 195, hasMore = true)

        val shown = liked.withoutMusic(songs)

        assertEquals(listOf("v1", "v2"), shown.videos.map { it.id })
        assertEquals(4805, shown.total)
        assertEquals(true, shown.hasMore)
    }

    @Test
    fun `with no liked songs read yet, liked videos stay as they are`() {
        val liked = AccountListRead(videos = listOf(video("v1")), total = 10)

        assertEquals(liked, liked.withoutMusic(AccountListRead()))
    }
}
