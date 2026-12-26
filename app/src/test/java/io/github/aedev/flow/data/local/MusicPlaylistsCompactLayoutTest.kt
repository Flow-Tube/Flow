package io.github.aedev.flow.data.local

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.playlist.PlaylistCardColour
import org.junit.Test

class MusicPlaylistsCompactLayoutTest {
    @Test
    fun `music follows the shared choice until it has its own`() {
        assertThat(resolveMusicPlaylistsCompactLayout(musicValue = null, sharedValue = null)).isFalse()
        assertThat(resolveMusicPlaylistsCompactLayout(musicValue = null, sharedValue = true)).isTrue()
        assertThat(resolveMusicPlaylistsCompactLayout(musicValue = null, sharedValue = false)).isFalse()
    }

    @Test
    fun `music's own choice wins over the shared one`() {
        assertThat(resolveMusicPlaylistsCompactLayout(musicValue = false, sharedValue = true)).isFalse()
        assertThat(resolveMusicPlaylistsCompactLayout(musicValue = true, sharedValue = false)).isTrue()
    }

    @Test
    fun `card colour defaults to the artwork`() {
        assertThat(PlaylistCardColour.fromStored(null)).isEqualTo(PlaylistCardColour.ARTWORK)
        assertThat(PlaylistCardColour.fromStored("bogus")).isEqualTo(PlaylistCardColour.ARTWORK)
        PlaylistCardColour.entries.forEach { assertThat(PlaylistCardColour.fromStored(it.name)).isEqualTo(it) }
    }
}
