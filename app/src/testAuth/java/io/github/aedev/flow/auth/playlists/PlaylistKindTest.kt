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
    fun `official-source songs count as music, as in a playlist read live`() {
        val live =
            List(13) { item("MUSIC_VIDEO_TYPE_OMV") } + item("MUSIC_VIDEO_TYPE_ATV") +
                List(7) { item("MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC") } + item(null)
        val recaps = List(35) { item(null) } + item("MUSIC_VIDEO_TYPE_UGC")

        assertThat(isMusic(live)).isTrue()
        assertThat(isMusic(recaps)).isFalse()
    }

    @Test
    fun `an empty playlist is not judged`() {
        assertThat(isMusic(emptyList())).isNull()
    }
}
