package io.github.aedev.flow.auth.playlists

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.models.SongItem
import org.junit.Test

class PlaylistKindTest {
    private fun item(type: String?) = SongItem(id = "x", title = "x", artists = emptyList(), musicVideoType = type, thumbnail = "")

    @Test
    fun `a playlist of songs and official music videos is a music playlist`() {
        val songs = listOf(item("MUSIC_VIDEO_TYPE_ATV"), item("MUSIC_VIDEO_TYPE_OMV"), item("MUSIC_VIDEO_TYPE_UGC"))

        assertThat(isMusic(songs)).isTrue()
    }

    @Test
    fun `a playlist of uploads is a video playlist`() {
        val videos = listOf(item("MUSIC_VIDEO_TYPE_UGC"), item("MUSIC_VIDEO_TYPE_UGC"), item(null), item("MUSIC_VIDEO_TYPE_ATV"))

        assertThat(isMusic(videos)).isFalse()
    }

    @Test
    fun `an empty playlist is not judged`() {
        assertThat(isMusic(emptyList())).isNull()
    }
}
