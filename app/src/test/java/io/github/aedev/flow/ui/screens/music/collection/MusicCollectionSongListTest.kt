package io.github.aedev.flow.ui.screens.music.collection

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import org.junit.Test

class MusicCollectionSongListTest {
    private fun track(
        id: String,
        duration: Int = 0,
    ) = MusicTrack(videoId = id, title = id, artist = "Ada", thumbnailUrl = "", duration = duration)

    @Test
    fun `the loaded songs keep their details and the rest follow by name`() {
        val loaded = listOf(track("a", 200), track("b", 210))

        val whole = wholePlaylist(loaded, listOf(track("a"), track("b"), track("c"), track("d")))

        assertThat(whole.map { it.videoId }).containsExactly("a", "b", "c", "d").inOrder()
        assertThat(whole.map { it.duration }).containsExactly(200, 210, 0, 0).inOrder()
    }

    @Test
    fun `a loaded song missing from the list stays, and one listed twice comes once`() {
        val whole = wholePlaylist(listOf(track("a"), track("gone")), listOf(track("a"), track("c"), track("c")))

        assertThat(whole.map { it.videoId }).containsExactly("a", "gone", "c").inOrder()
    }
}
