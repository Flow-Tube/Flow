package io.github.aedev.flow.data.video

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DefaultDownloadSelectionTest {
    @Test
    fun `picks the tallest quality at or below the default`() {
        assertThat(DefaultDownloadSelection.pickHeight(listOf(2160, 1080, 720, 480), target = 1080)).isEqualTo(1080)
        assertThat(DefaultDownloadSelection.pickHeight(listOf(1440, 720, 360), target = 1080)).isEqualTo(720)
    }

    @Test
    fun `falls back to the smallest quality when all are above the default`() {
        assertThat(DefaultDownloadSelection.pickHeight(listOf(1080, 720), target = 480)).isEqualTo(720)
    }

    @Test
    fun `no default takes the tallest quality`() {
        assertThat(DefaultDownloadSelection.pickHeight(listOf(720, 2160, 1080), target = 0)).isEqualTo(2160)
    }

    @Test
    fun `nothing to pick from returns null`() {
        assertThat(DefaultDownloadSelection.pickHeight(emptyList(), target = 720)).isNull()
        assertThat(DefaultDownloadSelection.pickHeight(listOf(0), target = 720)).isNull()
    }

    @Test
    fun `the preferred codec comes first, then the download priority`() {
        assertThat(DefaultDownloadSelection.rankCodecs(listOf("av1", "h264", "vp9"), preferred = "av1", sdk = 35))
            .containsExactly("av1", "vp9", "h264")
            .inOrder()
        assertThat(DefaultDownloadSelection.rankCodecs(listOf("av1", "h264", "vp9"), preferred = null, sdk = 35))
            .containsExactly("vp9", "h264", "av1")
            .inOrder()
    }

    @Test
    fun `before Android 12 h264 comes first unless vp9 is the preferred codec`() {
        assertThat(DefaultDownloadSelection.rankCodecs(listOf("av1", "h264", "vp9"), preferred = null, sdk = 30))
            .containsExactly("h264", "vp9", "av1")
            .inOrder()
        assertThat(DefaultDownloadSelection.rankCodecs(listOf("h264", "vp9"), preferred = "vp9", sdk = 30).first()).isEqualTo("vp9")
    }
}
