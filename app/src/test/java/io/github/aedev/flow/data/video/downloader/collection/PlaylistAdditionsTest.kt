package io.github.aedev.flow.data.video.downloader.collection

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaylistAdditionsTest {
    @Test
    fun `a video the download never saw is new, in list order`() {
        assertThat(PlaylistAdditions.newIds(listOf("c", "a", "b", "d"), members = setOf("a", "b"))).containsExactly("c", "d").inOrder()
    }

    @Test
    fun `a video left out of the download is not new`() {
        assertThat(PlaylistAdditions.newIds(listOf("a", "left_out"), members = setOf("a", "left_out"))).isEmpty()
    }

    @Test
    fun `a video removed upstream that is listed again is not new`() {
        assertThat(PlaylistAdditions.newIds(listOf("returned"), members = setOf("returned"))).isEmpty()
    }

    @Test
    fun `a video listed twice counts once`() {
        assertThat(PlaylistAdditions.newIds(listOf("x", "a", "x"), members = setOf("a"))).containsExactly("x")
    }

    @Test
    fun `an empty list or one fully known has nothing new`() {
        assertThat(PlaylistAdditions.newIds(emptyList(), members = setOf("a"))).isEmpty()
        assertThat(PlaylistAdditions.newIds(listOf("a"), members = setOf("a"))).isEmpty()
        assertThat(PlaylistAdditions.newIds(listOf("a"), members = emptySet())).containsExactly("a")
    }
}
