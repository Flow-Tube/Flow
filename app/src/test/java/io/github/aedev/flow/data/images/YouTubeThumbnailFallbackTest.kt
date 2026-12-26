package io.github.aedev.flow.data.images

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class YouTubeThumbnailFallbackTest {
    @Test
    fun `each large file falls back to the smaller ones, ending on hqdefault`() {
        assertThat(YouTubeThumbnailFallback.urls("https://i.ytimg.com/vi/abc/maxresdefault.jpg"))
            .containsExactly(
                "https://i.ytimg.com/vi/abc/maxresdefault.jpg",
                "https://i.ytimg.com/vi/abc/hq720.jpg",
                "https://i.ytimg.com/vi/abc/sddefault.jpg",
                "https://i.ytimg.com/vi/abc/hqdefault.jpg",
            ).inOrder()
        assertThat(YouTubeThumbnailFallback.urls("https://i.ytimg.com/vi_webp/abc/sddefault.webp"))
            .containsExactly(
                "https://i.ytimg.com/vi_webp/abc/sddefault.webp",
                "https://i.ytimg.com/vi/abc/hqdefault.jpg",
            ).inOrder()
    }

    @Test
    fun `a signed hq720 link keeps its query and still falls back`() {
        val signed = "https://i.ytimg.com/vi/abc/hq720.jpg?sqp=-oaymwEXCNAFEJQDSFryq4qpAwkIARUAAIhCGAE=&rs=AOn4CLB"
        assertThat(YouTubeThumbnailFallback.urls(signed))
            .containsExactly(
                signed,
                "https://i.ytimg.com/vi/abc/sddefault.jpg",
                "https://i.ytimg.com/vi/abc/hqdefault.jpg",
            ).inOrder()
    }

    @Test
    fun `small files, frames and other hosts are not touched`() {
        assertThat(YouTubeThumbnailFallback.urls("https://i.ytimg.com/vi/abc/hqdefault.jpg")).isNull()
        assertThat(YouTubeThumbnailFallback.urls("https://i.ytimg.com/vi/abc/frame0.jpg")).isNull()
        assertThat(YouTubeThumbnailFallback.urls("https://lh3.googleusercontent.com/abc=w544-h544")).isNull()
    }
}
