package io.github.aedev.flow.ui.screens.library

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.images.SavedPostImage
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.video.DownloadedVideo
import io.mockk.mockk
import org.junit.Test

class DownloadsFilteringTest {
    private fun download(
        id: String,
        title: String,
        channel: String,
        size: Long,
        at: Long,
    ) = DownloadedVideo(
        video =
            Video(
                id = id,
                title = title,
                channelName = channel,
                channelId = "UC$id",
                thumbnailUrl = "",
                duration = 60,
                viewCount = 0,
                uploadDate = "",
            ),
        filePath = "/downloads/$id.mp4",
        downloadedAt = at,
        fileSize = size,
    )

    private val downloads =
        listOf(
            download("a", "Casting aluminium", "Foundry Friday", size = 300, at = 1),
            download("b", "Bench restore", "Bench Notes", size = 900, at = 3),
            download("c", "Cutting dovetails", "Oak and Iron", size = 100, at = 2),
        )

    @Test
    fun `search matches title or channel, ignoring case`() {
        assertThat(downloads.filterAndSort("bench", DownloadSort.NEWEST).map { it.video.id }).containsExactly("b")
        assertThat(downloads.filterAndSort("OAK", DownloadSort.NEWEST).map { it.video.id }).containsExactly("c")
    }

    @Test
    fun `a blank query keeps everything`() {
        assertThat(downloads.filterAndSort("  ", DownloadSort.NEWEST)).hasSize(3)
    }

    @Test
    fun `each order sorts by what it names`() {
        assertThat(downloads.filterAndSort("", DownloadSort.NEWEST).map { it.video.id }).containsExactly("b", "c", "a").inOrder()
        assertThat(downloads.filterAndSort("", DownloadSort.OLDEST).map { it.video.id }).containsExactly("a", "c", "b").inOrder()
        assertThat(downloads.filterAndSort("", DownloadSort.LARGEST).map { it.video.id }).containsExactly("b", "a", "c").inOrder()
        assertThat(downloads.filterAndSort("", DownloadSort.TITLE).map { it.video.id }).containsExactly("b", "a", "c").inOrder()
        assertThat(downloads.filterAndSort("", DownloadSort.CHANNEL).map { it.video.id }).containsExactly("b", "a", "c").inOrder()
    }

    @Test
    fun `saved images are searched by channel and keep a post in order`() {
        fun image(
            name: String,
            at: Long,
        ) = SavedPostImage(mockk(), name, sizeBytes = 1, savedAtSeconds = at)
        val images = listOf(image("Oak - a-2.jpg", 5), image("Bench - b-1.jpg", 9), image("Oak - a-1.jpg", 5))

        assertThat(images.filterAndSortImages("", DownloadSort.NEWEST).map { it.name })
            .containsExactly("Bench - b-1.jpg", "Oak - a-1.jpg", "Oak - a-2.jpg")
            .inOrder()
        assertThat(images.filterAndSortImages("oak", DownloadSort.NEWEST)).hasSize(2)
    }

    @Test
    fun `images get a tab only once there is one`() {
        assertThat(DownloadsTab.available(hasImages = false)).containsExactly(DownloadsTab.VIDEOS, DownloadsTab.MUSIC).inOrder()
        assertThat(DownloadsTab.available(hasImages = true)).contains(DownloadsTab.IMAGES)
    }
}
