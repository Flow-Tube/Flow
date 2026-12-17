package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_UGC
import org.junit.Test

class MusicVideoMatchTest {
    private val greedy = MusicTrack(videoId = "song", title = "greedy", artist = "Tate McRae", thumbnailUrl = "", duration = 131)

    private fun row(
        id: String,
        title: String,
        artist: String = "Tate McRae",
        type: String = MUSIC_VIDEO_TYPE_OMV,
        seconds: Int? = 140,
    ) = SongItem(id = id, title = title, artists = listOf(Artist(artist, null)), duration = seconds, musicVideoType = type, thumbnail = "")

    @Test
    fun `the official video of the same song is taken past fan uploads and other takes`() {
        val rows =
            listOf(
                row("fan", "Tate McRae - Greedy", artist = "Some Fan", type = MUSIC_VIDEO_TYPE_UGC),
                row("remix", "greedy (Ian Asher Remix)"),
                row("live", "greedy (Live from The TODAY SHOW)"),
                row("official", "greedy (Official Video)"),
            )

        assertThat(MusicVideoMatch.officialVideo(greedy, rows)).isEqualTo("official")
    }

    @Test
    fun `another artist's song of the same name is not the video`() {
        assertThat(MusicVideoMatch.officialVideo(greedy, listOf(row("other", "Greedy", artist = "Ariana Grande")))).isNull()
    }

    @Test
    fun `a teaser much shorter than the song is not the video`() {
        assertThat(MusicVideoMatch.officialVideo(greedy, listOf(row("teaser", "greedy", seconds = 30)))).isNull()
    }

    @Test
    fun `a live song takes its live video, and a featured artist does not get in the way`() {
        val live = greedy.copy(title = "greedy (Live)")
        val featured = greedy.copy(title = "greedy (feat. Someone)")

        assertThat(MusicVideoMatch.officialVideo(live, listOf(row("live", "greedy (Live)")))).isEqualTo("live")
        assertThat(
            MusicVideoMatch.officialVideo(featured, listOf(row("official", "greedy ft. Someone (Official Video)"))),
        ).isEqualTo("official")
    }

    @Test
    fun `the song's own upload is never its video`() {
        assertThat(MusicVideoMatch.officialVideo(greedy, listOf(row("song", "greedy")))).isNull()
    }
}
