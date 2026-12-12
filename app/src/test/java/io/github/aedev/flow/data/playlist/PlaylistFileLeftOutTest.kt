package io.github.aedev.flow.data.playlist

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Video
import org.junit.Test

class PlaylistFileLeftOutTest {
    private fun video(id: String) =
        Video(id = id, title = id, channelName = "", channelId = "", thumbnailUrl = "", duration = 0, viewCount = 0, uploadDate = "")

    @Test
    fun `device files are counted as left out of a saved playlist`() {
        assertThat(PlaylistFileCodec.leftOut(listOf(video("dQw4w9WgXcQ"), video("local_42"), video("local_7")))).isEqualTo(2)
    }

    @Test
    fun `a playlist of youtube videos leaves nothing out`() {
        assertThat(PlaylistFileCodec.leftOut(listOf(video("dQw4w9WgXcQ")))).isEqualTo(0)
    }
}
