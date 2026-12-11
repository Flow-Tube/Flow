package io.github.aedev.flow.data.images

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** A playlist cover is its first song's stored thumbnail; the header and cards draw it without knowing that song's id. */
class PlaylistCoverArtworkTest {
    @Test
    fun `a YouTube Music song's small thumbnail is asked for at the header size`() {
        val cover = MusicArtwork(videoId = "", thumbnailUrl = "https://lh3.googleusercontent.com/abc=w120-h120-l90-rj")

        assertThat(cover.urls(900, 900)).containsExactly("https://lh3.googleusercontent.com/abc=w1024-h1024-l90-rj")
    }

    @Test
    fun `a video frame cover keeps the id its URL names`() {
        val cover = MusicArtwork(videoId = "", thumbnailUrl = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg")

        assertThat(cover.urls(900, 900)).containsExactly("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg")
        assertThat(cover.urls(154, 154)).containsExactly("https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg")
    }

    @Test
    fun `a cover on the device passes through unchanged`() {
        assertThat(MusicArtwork("", "file:///data/user/0/cover.jpg").urls(900, 900)).containsExactly("file:///data/user/0/cover.jpg")
        assertThat(MusicArtwork("", "content://media/external/images/1").urls(900, 900))
            .containsExactly("content://media/external/images/1")
    }
}
