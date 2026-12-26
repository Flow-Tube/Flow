package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.MusicVideoFacts
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.MusicResponsiveListItemRenderer.Companion.MUSIC_VIDEO_TYPE_PODCAST_EPISODE
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Test
import java.io.IOException

class MusicVideoArtworkTest {
    private val paired: JsonElement =
        Json.parseToJsonElement(
            """{"x":[{"playlistPanelVideoWrapperRenderer":{
            |"primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"song"}},
            |"counterpart":[{"counterpartRenderer":{"playlistPanelVideoRenderer":{"videoId":"video",
            |"navigationEndpoint":{"watchEndpoint":{"watchEndpointMusicSupportedConfigs":
            |{"watchEndpointMusicConfig":{"musicVideoType":"MUSIC_VIDEO_TYPE_OMV"}}}}}}}]}}]}
            """.trimMargin(),
        )
    private val unpaired: JsonElement = Json.parseToJsonElement("""{"x":[]}""")
    private val song = MusicTrack(videoId = "song", title = "Blinding Lights", artist = "The Weeknd", thumbnailUrl = "", duration = 200)
    private val officialRow =
        SongItem(
            id = "found",
            title = "Blinding Lights",
            artists = listOf(Artist("The Weeknd", null)),
            duration = 215,
            musicVideoType = MUSIC_VIDEO_TYPE_OMV,
            thumbnail = "",
        )
    private val episodeRow = officialRow.copy(id = "episode", duration = null, musicVideoType = MUSIC_VIDEO_TYPE_PODCAST_EPISODE)
    private val confirmed = mutableListOf<String>()
    private var factsAnswer: (String) -> MusicVideoFacts = { MusicVideoFacts(MUSIC_VIDEO_TYPE_OMV, 210) }
    private var signedIn = false
    private val asked = mutableListOf<String>()
    private val searched = mutableListOf<String>()
    private val resolved = mutableListOf<String>()
    private val heights = mutableListOf<Int>()
    private var nextAnswer: () -> JsonElement = { paired }
    private var searchAnswer: () -> List<SongItem> = { listOf(officialRow) }
    private var stream: MusicVideoStream? = MusicVideoStream("https://rr1.googlevideo.com/videoplayback?c=VISIONOS", "<MPD/>", 200_000L)
    private var clock = 0L
    private val artwork =
        MusicVideoArtwork(
            signedIn = { signedIn },
            fetchNext = { songId ->
                asked += songId
                nextAnswer()
            },
            searchVideos = { query ->
                searched += query
                searchAnswer()
            },
            videoFacts = { videoId ->
                confirmed += videoId
                factsAnswer(videoId)
            },
            resolveStream = { videoId, maxHeight ->
                resolved += videoId
                heights += maxHeight
                stream
            },
            now = { clock },
        )

    @Test
    fun `a signed-in pairing shows its video's clips from one stream, with no search`() =
        runTest {
            signedIn = true

            val loop = artwork.loopFor(song)?.musicVideo

            assertThat(loop?.videoId).isEqualTo("video")
            assertThat(loop?.dashManifest).isEqualTo("<MPD/>")
            assertThat(loop?.clips).hasSize(4)
            assertThat(resolved).containsExactly("video")
            assertThat(searched).isEmpty()
        }

    @Test
    fun `a picked video plays without a search, resolves again when dropped, and leaves the song's own video alone`() =
        runTest {
            assertThat(artwork.loopFor(song, pickedVideoId = "picked")?.musicVideo?.videoId).isEqualTo("picked")
            assertThat(searched).isEmpty()

            artwork.forgetStream(song.videoId)
            artwork.loopFor(song, pickedVideoId = "picked")
            assertThat(resolved).containsExactly("picked", "picked")

            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("found")
        }

    @Test
    fun `without a session the video is searched for and the pairing is never asked`() =
        runTest {
            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("found")
            assertThat(asked).isEmpty()
            assertThat(searched).containsExactly("Blinding Lights The Weeknd")
        }

    @Test
    fun `a signed-in song with no pairing falls back to the search`() =
        runTest {
            signedIn = true
            nextAnswer = { unpaired }

            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("found")
            assertThat(asked).containsExactly("song")
            assertThat(searched).hasSize(1)
        }

    @Test
    fun `the lookup runs once per song, found or not`() =
        runTest {
            artwork.loopFor(song)
            artwork.loopFor(song)
            searchAnswer = { emptyList() }
            val lonely = song.copy(videoId = "lonely", title = "Lonely")
            assertThat(artwork.loopFor(lonely)).isNull()
            assertThat(artwork.loopFor(lonely)).isNull()

            assertThat(searched)
                .containsExactly("Blinding Lights The Weeknd", "Lonely The Weeknd", "Lonely")
                .inOrder()
        }

    @Test
    fun `a miss is searched for with the album, then the title alone, and stops at the first video`() =
        runTest {
            val filmSong = song.copy(title = "Blinding Lights", album = "After Hours")
            searchAnswer = { if (searched.size < 2) emptyList() else listOf(officialRow) }

            assertThat(artwork.loopFor(filmSong)?.musicVideo?.videoId).isEqualTo("found")
            assertThat(searched).containsExactly("Blinding Lights The Weeknd", "Blinding Lights After Hours").inOrder()

            searched.clear()
            searchAnswer = { emptyList() }
            assertThat(artwork.loopFor(filmSong.copy(videoId = "none", album = "Unknown Album"))).isNull()
            assertThat(searched).containsExactly("Blinding Lights The Weeknd", "Blinding Lights").inOrder()
        }

    @Test
    fun `an episode is asked about only when no search lists an official video`() =
        runTest {
            searchAnswer = { if (searched.size < 2) listOf(episodeRow) else listOf(officialRow) }
            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("found")
            assertThat(confirmed).isEmpty()

            searchAnswer = { listOf(episodeRow) }
            val other = song.copy(videoId = "other")
            assertThat(artwork.loopFor(other)?.musicVideo?.videoId).isEqualTo("episode")
            artwork.loopFor(other)
            assertThat(confirmed).containsExactly("episode")
        }

    @Test
    fun `an episode that is no official video is passed over, and only three are asked about`() =
        runTest {
            searchAnswer = { List(5) { episodeRow.copy(id = "episode$it") } }
            factsAnswer = { MusicVideoFacts(if (it == "episode1") MUSIC_VIDEO_TYPE_OMV else null, 210) }
            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("episode1")

            confirmed.clear()
            factsAnswer = { MusicVideoFacts(null, 210) }
            assertThat(artwork.loopFor(song.copy(videoId = "none"))).isNull()
            assertThat(confirmed).containsExactly("episode0", "episode1", "episode2").inOrder()
        }

    @Test
    fun `an episode that could not be asked about is not kept as a miss`() =
        runTest {
            searchAnswer = { listOf(episodeRow) }
            factsAnswer = { throw IOException("offline") }
            assertThat(runCatching { artwork.loopFor(song) }.isFailure).isTrue()

            factsAnswer = { MusicVideoFacts(MUSIC_VIDEO_TYPE_OMV, 210) }
            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("episode")
        }

    @Test
    fun `a video with no stream to play here is skipped, and asked about again after five minutes`() =
        runTest {
            stream = null
            assertThat(artwork.loopFor(song)).isNull()
            clock = 4 * 60_000L
            assertThat(artwork.loopFor(song)).isNull()
            assertThat(resolved).hasSize(1)

            clock = 6 * 60_000L
            stream = MusicVideoStream("https://rr1.googlevideo.com/videoplayback?c=VISIONOS", "<MPD/>", 200_000L)
            assertThat(artwork.loopFor(song)).isNotNull()
            assertThat(resolved).hasSize(2)
        }

    @Test
    fun `a stream is reused for half an hour, and resolved again once its URL stops playing`() =
        runTest {
            artwork.loopFor(song)
            clock = 29 * 60_000L
            artwork.loopFor(song)
            assertThat(resolved).hasSize(1)

            artwork.forgetStream("song")
            artwork.loopFor(song)
            assertThat(resolved).hasSize(2)
            assertThat(searched).hasSize(1)

            clock += 31 * 60_000L
            artwork.loopFor(song)
            assertThat(resolved).hasSize(3)
        }

    @Test
    fun `a failed search is not kept as a miss`() =
        runTest {
            searchAnswer = { throw IOException("offline") }
            assertThat(runCatching { artwork.loopFor(song) }.isFailure).isTrue()
            searchAnswer = { listOf(officialRow) }

            assertThat(artwork.loopFor(song)).isNotNull()
            assertThat(searched).hasSize(2)
        }

    @Test
    fun `a failed pairing with nothing found by search is not kept as a miss`() =
        runTest {
            signedIn = true
            nextAnswer = { throw IOException("offline") }
            searchAnswer = { emptyList() }
            assertThat(artwork.loopFor(song)).isNull()
            nextAnswer = { paired }

            assertThat(artwork.loopFor(song)?.musicVideo?.videoId).isEqualTo("video")
            assertThat(asked).hasSize(2)
        }

    @Test
    fun `short clips at 480p by default, and the whole video loops when asked`() =
        runTest {
            assertThat(artwork.loopFor(song)?.musicVideo?.clips).hasSize(4)
            assertThat(heights).containsExactly(480)

            val whole = artwork.loopFor(song, MusicVideoArtworkOptions(length = MusicVideoArtworkLength.FULL_VIDEO))?.musicVideo

            assertThat(whole?.clips).isEmpty()
            assertThat(resolved).hasSize(1)
        }

    @Test
    fun `another quality resolves its own stream and keeps the pairing`() =
        runTest {
            artwork.loopFor(song)
            artwork.loopFor(song, MusicVideoArtworkOptions(quality = MusicVideoArtworkQuality.P720))
            artwork.loopFor(song, MusicVideoArtworkOptions(quality = MusicVideoArtworkQuality.P720))

            assertThat(heights).containsExactly(480, 720).inOrder()
            assertThat(searched).hasSize(1)
        }
}
