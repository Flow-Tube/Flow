package io.github.aedev.flow.data.video

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class SavableQueueTest {
    @Test
    fun `a repeated video is kept once and files on the phone are left out`() {
        val queue = listOf("b", "local_7", "a", "b", "c").map(::video)

        assertThat(savableQueue(queue).map(Video::id)).containsExactly("b", "a", "c").inOrder()
    }

    @Test
    fun `a queue of only phone files has nothing to save`() {
        assertThat(savableQueue(listOf(video("local_1"), video("local_2")))).isEmpty()
    }

    private fun video(id: String) =
        Video(
            id = id,
            title = id,
            channelName = "Channel",
            channelId = "UC",
            thumbnailUrl = "",
            duration = 60,
            viewCount = 0,
            uploadDate = "",
        )
}
