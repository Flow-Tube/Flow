package io.github.aedev.flow.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class YouTubeAppUrlTest {
    @Test
    fun `the app link names the video and is no web link`() {
        assertThat(youtubeAppUrl("abc123")).isEqualTo("vnd.youtube:abc123")
    }
}
