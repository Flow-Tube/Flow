package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VideoInstanceTest {
    @Test
    fun `an address without a scheme is https`() {
        assertThat(VideoInstance.normalizeUrl(" inv.example.com/ ")).isEqualTo("https://inv.example.com")
    }

    @Test
    fun `a server at home keeps http, its port and its path`() {
        assertThat(VideoInstance.normalizeUrl("http://192.168.1.20:3000")).isEqualTo("http://192.168.1.20:3000")
        assertThat(VideoInstance.normalizeUrl("https://example.com/piped/")).isEqualTo("https://example.com/piped")
    }

    @Test
    fun `a page copied from the browser is cut down to its server`() {
        assertThat(VideoInstance.normalizeUrl("https://inv.example.com/watch?v=abc#t=1")).isEqualTo("https://inv.example.com")
        assertThat(VideoInstance.normalizeUrl("https://inv.example.com/feed/popular")).isEqualTo("https://inv.example.com")
    }

    @Test
    fun `text that is no address is refused`() {
        listOf("", "   ", "two words", "ftp://example.com", "https://").forEach {
            assertThat(VideoInstance.normalizeUrl(it)).isNull()
        }
    }
}
