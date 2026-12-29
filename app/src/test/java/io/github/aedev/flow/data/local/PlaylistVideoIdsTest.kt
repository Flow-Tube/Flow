package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaylistVideoIdsTest {
    @Test
    fun `a Takeout row gives the id in its first column`() {
        assertThat(playlistVideoIds("wxmYUyLS47w,2026-02-25T19:35:57+00:00")).containsExactly("wxmYUyLS47w")
        assertThat(playlistVideoIds("\uFEFFwxmYUyLS47w")).containsExactly("wxmYUyLS47w")
        assertThat(playlistVideoIds("\"wxmYUyLS47w\",\"2026-02-25\"")).containsExactly("wxmYUyLS47w")
    }

    @Test
    fun `every kind of video link is read`() {
        listOf(
            "https://www.youtube.com/watch?v=wxmYUyLS47w",
            "https://www.youtube.com/watch?v=wxmYUyLS47w&list=PLabc&index=3",
            "https://youtu.be/wxmYUyLS47w?t=10",
            "https://www.youtube.com/shorts/wxmYUyLS47w",
            "https://music.youtube.com/watch?v=wxmYUyLS47w",
            "youtube.com/watch?v=wxmYUyLS47w",
            "A title, https://youtu.be/wxmYUyLS47w, 2026-02-25",
        ).forEach { assertThat(playlistVideoIds(it)).containsExactly("wxmYUyLS47w") }
    }

    @Test
    fun `a link to a list of videos gives them all in order`() {
        assertThat(playlistVideoIds("https://www.youtube.com/watch_videos?video_ids=wxmYUyLS47w,dQw4w9WgXcQ"))
            .containsExactly("wxmYUyLS47w", "dQw4w9WgXcQ")
            .inOrder()
    }

    @Test
    fun `headers, notes and other links name no video`() {
        listOf("Video ID,Playlist Video Creation Timestamp", "Video-ID,Zeit", "", "my songs", "https://example.com/watch?v=wxmYUyLS47w")
            .forEach { assertThat(playlistVideoIds(it)).isEmpty() }
    }
}
