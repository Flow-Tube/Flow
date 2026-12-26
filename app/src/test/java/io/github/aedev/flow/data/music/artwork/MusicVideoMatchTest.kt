package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.MusicVideoFacts
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.MusicResponsiveListItemRenderer.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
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
    fun `a film song's video credited to its singers counts, whoever the song names first`() {
        val song = greedy.copy(title = "Allah Maaf Kare", artist = "Pritam, Sonu Nigam, Shilpa Rao & Irshad Kamil", duration = 231)

        assertThat(MusicVideoMatch.officialVideo(song, listOf(row("film", "Allah Maaf Kare", "Shilpa Rao & Sonu Nigam", seconds = 201))))
            .isEqualTo("film")
        assertThat(MusicVideoMatch.officialVideo(song, listOf(row("other", "Allah Maaf Kare", "Someone Else", seconds = 231)))).isNull()
    }

    @Test
    fun `a song that credits all its singers in one name finds a video far down the page`() {
        val credits = "SUZANNE,SAUMAYA RAO, SAJID-WAJID, WAJID,SHABIR AHMAD"
        val song = greedy.copy(title = "LE LE MAZAA LE", artist = credits, artists = listOf(MusicArtist(credits)), duration = 251)
        val fans = List(18) { row("fan$it", "Le Le Mazaa Le", "Some Fan", type = MUSIC_VIDEO_TYPE_UGC) }
        val film = row("film", "LE LE MAZAA LE", "Sowmya Raoh, WAJID,SHABIR AHMAD", seconds = 272)

        assertThat(MusicVideoMatch.officialVideo(song, fans + film)).isEqualTo("film")
    }

    @Test
    fun `of several official videos the one closest to the song's length wins`() {
        val song = greedy.copy(title = "Bol Do Na Zara", artist = "Armaan Malik", duration = 293)
        val rows =
            listOf(
                row("short", "Bol Do Na Zara", "Armaan Malik", seconds = 235),
                row("full", "Bol Do Na Zara", "Armaan Malik", seconds = 294),
                row("unknown", "Bol Do Na Zara", "Armaan Malik", seconds = null),
            )

        assertThat(MusicVideoMatch.officialVideo(song, rows)).isEqualTo("full")
        assertThat(MusicVideoMatch.officialVideo(song.copy(duration = 0), rows)).isEqualTo("short")
    }

    @Test
    fun `a synthwave or lofi version is another take`() {
        val song = greedy.copy(title = "Kesariya", artist = "Pritam & Arijit Singh")

        assertThat(MusicVideoMatch.officialVideo(song, listOf(row("synth", "Kesariya (Synthwave)", "Pritam")))).isNull()
        assertThat(MusicVideoMatch.officialVideo(song, listOf(row("lofi", "Kesariya (Lo-Fi)", "Pritam")))).isNull()
    }

    @Test
    fun `an official video listed as a podcast episode is one to ask about, not a match`() {
        val song = greedy.copy(title = "Tera Hone Laga Hoon", artist = "Pritam Chakraborty, Atif Aslam & Alisha Chinai", duration = 300)
        val rows =
            listOf(
                row("lofi", "Tera Hone Laga Hoon (Lofi Mix)", "Alisha Chinai", type = MUSIC_VIDEO_TYPE_PODCAST_EPISODE, seconds = null),
                row("fan", "Tera Hone Laga Hoon", "Some Fan", type = MUSIC_VIDEO_TYPE_PODCAST_EPISODE, seconds = null),
                row("label", "Tera Hone Laga Hoon", "Alisha Chinai", type = MUSIC_VIDEO_TYPE_PODCAST_EPISODE, seconds = null),
            )

        assertThat(MusicVideoMatch.officialVideo(song, rows)).isNull()
        assertThat(MusicVideoMatch.episodes(song, rows)).containsExactly("label")
        assertThat(MusicVideoMatch.confirms(song, MusicVideoFacts(MUSIC_VIDEO_TYPE_OMV, 299))).isTrue()
        assertThat(MusicVideoMatch.confirms(song, MusicVideoFacts(MUSIC_VIDEO_TYPE_OMV, 60))).isFalse()
        assertThat(MusicVideoMatch.confirms(song, MusicVideoFacts(MUSIC_VIDEO_TYPE_UGC, 299))).isFalse()
        assertThat(MusicVideoMatch.confirms(song, MusicVideoFacts(null, 299))).isFalse()
    }

    @Test
    fun `a video that credits the singers only as featured in its title still counts`() {
        val title = "Nachange Saari Raat (feat. Neeraj Shridhar & Tulsi Kumar)"
        val song = greedy.copy(title = title, artist = "Neeraj Shridhar & Tulsi Kumar", duration = 252)

        val film =
            row("film", "Nachange Saari Raat (From \"Junooniyat\") (feat. Tulsi Kumar & Neeraj Shridhar)", "Meet Bros.", seconds = 248)
        assertThat(MusicVideoMatch.officialVideo(song, listOf(film))).isEqualTo("film")

        val other = row("other", "Nachange Saari Raat ft. Someone Else (Official Video)", "Meet Bros.", seconds = 248)
        assertThat(MusicVideoMatch.officialVideo(song, listOf(other))).isNull()
    }

    @Test
    fun `a film video cut to three quarters of the song is not taken for a teaser`() {
        val song = greedy.copy(title = "Tum Se Hi", artist = "Pritam, Mohit Chauhan & Irshad Kamil", duration = 323)

        assertThat(MusicVideoMatch.officialVideo(song, listOf(row("film", "Tum Se Hi", "Mohit Chauhan", seconds = 242)))).isEqualTo("film")
        assertThat(MusicVideoMatch.officialVideo(song, listOf(row("cut", "Tum Se Hi", "Mohit Chauhan", seconds = 215)))).isNull()
    }

    @Test
    fun `the song's own upload is never its video`() {
        assertThat(MusicVideoMatch.officialVideo(greedy, listOf(row("song", "greedy")))).isNull()
    }
}
