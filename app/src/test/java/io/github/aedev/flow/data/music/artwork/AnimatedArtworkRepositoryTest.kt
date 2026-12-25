package io.github.aedev.flow.data.music.artwork

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.models.Album
import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class AnimatedArtworkRepositoryTest {
    private class MemoryCache : AnimatedArtworkCache {
        val entries = mutableMapOf<String, CachedLoop>()

        override suspend fun get(key: String) = entries[key]

        override suspend fun put(
            key: String,
            loop: CachedLoop,
        ) {
            entries[key] = loop
        }

        override suspend fun remove(key: String) {
            entries.remove(key)
        }
    }

    private val antiHero =
        MusicTrack(
            videoId = "a",
            title = "Anti-Hero",
            artist = "Taylor Swift",
            thumbnailUrl = "",
            duration = 201,
            album = "Midnights",
            artists = listOf(MusicArtist("Taylor Swift", "ts")),
        )
    private val loop = "https://mvod.itunes.apple.com/itunes-assets/loop.m3u8"
    private val tallLoop = "https://mvod.itunes.apple.com/itunes-assets/tall.m3u8"
    private val requests = mutableListOf<Map<String, String>>()
    private var answer: (Map<String, String>) -> ArtworkAnswer = { ArtworkAnswer("Anti-Hero", "Taylor Swift", loop) }
    private val searches = mutableListOf<String>()
    private var searchAnswer: (String) -> List<SongItem> = { emptyList() }
    private val catalogSearches = mutableListOf<Pair<String, String>>()
    private var catalogAnswer: (String) -> List<CatalogSong> = { emptyList() }
    private val canvasUrl = "https://canvaz.scdn.co/upload/artist/a/video/b.cnvs.mp4"
    private val canvasRequests = mutableListOf<Map<String, String>>()
    private var canvasAnswer: (Map<String, String>) -> CanvasAnswer = { CanvasAnswer("39LLxExYz6ewLAcYrzQQyP", canvasUrl) }
    private val zaraSa =
        antiHero.copy(
            videoId = "zv-tbc4F818",
            title = "Zara Sa (From \"Jannat\")",
            artists = listOf(MusicArtist("Pritam")),
            album = "I Love You...Forever",
        )
    private val powerBallad = zaraSa.copy(videoId = "Chp2DAqpKqU", title = "Zara Sa (Power Ballad)", album = "Jannat")

    private fun versionCanvas(params: Map<String, String>): CanvasAnswer =
        if (params["s"] == powerBallad.title) {
            CanvasAnswer("0s8kr3ffO4lW7YxusmRXfu", null)
        } else {
            CanvasAnswer("2J6qyaMWEolvvAgw4jE3tQ", canvasUrl)
        }

    private val musicVideoAsks = mutableListOf<String>()
    private val musicVideo =
        AnimatedLoop.musicVideo(MusicVideoLoop("mv", "https://rr1.googlevideo.com/videoplayback", null, listOf(LoopClip(0L, 3_000L))))
    private var clock = 0L
    private val cache = MemoryCache()
    private val repository =
        AnimatedArtworkRepository(
            fetch = { params ->
                requests += params
                answer(params)
            },
            fetchCanvas = { params ->
                canvasRequests += params
                canvasAnswer(params)
            },
            searchSongs = { query ->
                searches += query
                searchAnswer(query)
            },
            searchCatalog = { term, country ->
                catalogSearches += term to country
                catalogAnswer(term)
            },
            cache = cache,
            storefront = { "US" },
            now = { clock },
            musicVideoLoop = { track, _, picked ->
                musicVideoAsks += picked ?: track.videoId
                musicVideo
            },
        )

    @Test
    fun `a song's own choice asks only its source, whatever the order says`() =
        runTest {
            val order = listOf(ArtworkSource.APPLE_MUSIC)

            assertThat(repository.loopFor(antiHero, order, choice = ArtworkChoice(ArtworkSource.MUSIC_VIDEO))).isEqualTo(musicVideo)
            assertThat(repository.loopFor(antiHero, order, choice = ArtworkChoice(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
            assertThat(requests).isEmpty()
        }

    @Test
    fun `a picked result asks about itself alone, and once`() =
        runTest {
            val release = ArtworkChoice(ArtworkSource.APPLE_MUSIC, ArtworkPick("Midnights", id = "1649434004"))
            val canvas =
                ArtworkChoice(ArtworkSource.SPOTIFY_CANVAS, ArtworkPick("Lavender", words = ArtworkWords("Lavender", "Taylor", "Mid")))
            val video = ArtworkChoice(ArtworkSource.MUSIC_VIDEO, ArtworkPick("Live", id = "liveVideo"))

            listOf(release, release, canvas, canvas, video).forEach { repository.loopFor(antiHero, choice = it) }

            assertThat(requests.map { it["id"] }).containsExactly("1649434004")
            assertThat(canvasRequests).hasSize(1)
            assertThat(canvasRequests.single()).containsAtLeast("s", "Lavender", "a", "Taylor", "al", "Mid")
            assertThat(musicVideoAsks).containsExactly("liveVideo")
        }

    @Test
    fun `a still cover asks nothing, and a chosen source with no loop falls back to nothing else`() =
        runTest {
            canvasAnswer = { CanvasAnswer("39LLxExYz6ewLAcYrzQQyP", null) }

            assertThat(repository.loopFor(antiHero, choice = ArtworkChoice(source = null))).isNull()
            assertThat(canvasRequests).isEmpty()
            assertThat(repository.loopFor(antiHero, choice = ArtworkChoice(ArtworkSource.SPOTIFY_CANVAS))).isNull()
            assertThat(requests).isEmpty()
        }

    @Test
    fun `a song is asked for by title, artist, album and length in the viewer's storefront`() =
        runTest {
            assertThat(repository.loopFor(antiHero)?.square).isEqualTo(loop)

            assertThat(requests.single())
                .containsExactly("s", "Anti-Hero", "a", "Taylor Swift", "al", "Midnights", "d", "201", "storefront", "us")
        }

    @Test
    fun `songs of one album share a single lookup until it is stale`() =
        runTest {
            repository.loopFor(antiHero)
            repository.loopFor(antiHero.copy(videoId = "b", title = "Lavender Haze"))
            assertThat(requests).hasSize(1)

            clock += 15L * 24 * 60 * 60 * 1000
            repository.loopFor(antiHero)
            assertThat(requests).hasSize(2)
        }

    @Test
    fun `an album without a loop is remembered too, for less time`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift", null) }
            assertThat(repository.loopFor(antiHero)).isNull()
            repository.loopFor(antiHero)
            assertThat(requests).hasSize(1)

            clock += 4L * 24 * 60 * 60 * 1000
            repository.loopFor(antiHero)
            assertThat(requests).hasSize(2)
        }

    @Test
    fun `an answer naming another song is not trusted, and the plain title is tried next`() =
        runTest {
            val featured = antiHero.copy(title = "Anti-Hero (feat. Bleachers)")
            answer = { params ->
                if (params["s"] ==
                    "Anti-Hero"
                ) {
                    ArtworkAnswer("Anti-Hero", "Taylor Swift", loop)
                } else {
                    ArtworkAnswer("Karma", "Taylor Swift", "other")
                }
            }

            assertThat(repository.loopFor(featured)?.square).isEqualTo(loop)
            assertThat(requests.map { it["s"] }).containsExactly("Anti-Hero (feat. Bleachers)", "Anti-Hero").inOrder()
        }

    @Test
    fun `an unknown song is a miss, a failed request is not`() =
        runTest {
            answer = { ArtworkAnswer() }
            assertThat(repository.loopFor(antiHero)).isNull()
            assertThat(cache.entries).isNotEmpty()

            cache.entries.clear()
            answer = { throw IOException("429") }
            runCatching { repository.loopFor(antiHero) }
            assertThat(cache.entries).isEmpty()
        }

    @Test
    fun `a loop that stopped playing is forgotten and asked for again`() =
        runTest {
            repository.loopFor(antiHero)
            repository.forget(antiHero)
            repository.loopFor(antiHero)

            assertThat(requests).hasSize(2)
        }

    @Test
    fun `an album's tall loop is kept beside its square one`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift", loop, tallLoop) }

            assertThat(repository.loopFor(antiHero)).isEqualTo(AnimatedLoop(loop, tallLoop))
            assertThat(repository.loopFor(antiHero)).isEqualTo(AnimatedLoop(loop, tallLoop))
            assertThat(requests).hasSize(1)
        }

    @Test
    fun `an album with only a tall loop still counts as having one`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift", null, tallLoop) }

            assertThat(repository.loopFor(antiHero)).isEqualTo(AnimatedLoop(null, tallLoop))
        }

    @Test
    fun `a tall space takes the tall loop, then the square one`() {
        assertThat(AnimatedLoop(loop, tallLoop).urlFor(tallSpace = true)).isEqualTo(tallLoop)
        assertThat(AnimatedLoop(loop, null).urlFor(tallSpace = true)).isEqualTo(loop)
        assertThat(AnimatedLoop(loop, tallLoop).urlFor(tallSpace = false)).isEqualTo(loop)
        assertThat(AnimatedLoop(null, tallLoop).urlFor(tallSpace = false)).isNull()
    }

    @Test
    fun `a stored answer reads back as it was written`() {
        val found = CachedLoop(AnimatedLoop(loop, tallLoop), 42L)
        val missing = CachedLoop(null, 42L)
        val canvas = CachedLoop(AnimatedLoop.canvas(canvasUrl), 42L)

        assertThat(decodeCachedLoop(found.encoded())).isEqualTo(found)
        assertThat(decodeCachedLoop(missing.encoded())).isEqualTo(missing)
        assertThat(decodeCachedLoop(canvas.encoded())).isEqualTo(canvas)
    }

    @Test
    fun `an entry stored before tall loops is a miss, so the album is asked again`() {
        assertThat(decodeCachedLoop("42|$loop")).isNull()
        assertThat(decodeCachedLoop("42|")).isNull()
    }

    @Test
    fun `a miss from before releases were searched is asked again, but a saved loop is kept`() {
        assertThat(decodeCachedLoop("42||")).isNull()
        assertThat(decodeCachedLoop("42|$loop|")).isEqualTo(CachedLoop(AnimatedLoop(loop, null), 42L))
    }

    private val huaMain =
        MusicTrack(
            videoId = "h",
            title = "Hua Main",
            artist = "Raghav Chaitanya",
            thumbnailUrl = "",
            duration = 278,
            album = "Animal- Hindi",
            artists = listOf(MusicArtist("Raghav Chaitanya", "rc")),
        )

    private fun release(
        id: Long,
        album: String,
        tracks: Int,
    ) = CatalogSong("Hua Main", "Raghav Chaitanya & Pritam", id, album, "Pritam", tracks)

    @Test
    fun `a song whose album has no loop finds the loop on its other release`() =
        runTest {
            catalogAnswer = {
                listOf(
                    release(1727144163, "ANIMAL (Deluxe Edition Album)", 18),
                    release(1718278225, "ANIMAL (Original Motion Picture Soundtrack)", 9),
                )
            }
            answer = { params ->
                when (params["id"]) {
                    null -> ArtworkAnswer("Hua Main", "Raghav Chaitanya & Pritam", albumId = "1727144163")
                    "1718278225" -> ArtworkAnswer("ANIMAL", "Various", loop, tallLoop, "1718278225")
                    else -> ArtworkAnswer("ANIMAL (Deluxe Edition Album)", "Various", albumId = params["id"])
                }
            }

            assertThat(repository.loopFor(huaMain)).isEqualTo(AnimatedLoop(loop, tallLoop))

            assertThat(catalogSearches.single()).isEqualTo("Hua Main Raghav Chaitanya" to "us")
            assertThat(requests.mapNotNull { it["id"] }).containsExactly("1718278225")
            assertThat(requests.last()["storefront"]).isEqualTo("us")
        }

    @Test
    fun `a recommended row with one artist string and no album still finds the loop`() =
        runTest {
            val recommended = huaMain.copy(artist = "Raghav Chaitanya, Pritam, Manoj Muntashir", album = "", artists = emptyList())
            searchAnswer = {
                listOf(
                    SongItem(
                        id = "65-VQkyE72I",
                        title = "Hua Main",
                        artists = listOf(Artist("Raghav Chaitanya", "rc")),
                        album = Album("Animal- Hindi", "a"),
                        duration = 278,
                        thumbnail = "",
                        musicVideoType = MUSIC_VIDEO_TYPE_ATV,
                    ),
                )
            }
            catalogAnswer = { listOf(release(1718278225, "ANIMAL (Original Motion Picture Soundtrack)", 9)) }
            answer = { params ->
                if (params["id"] == "1718278225") {
                    ArtworkAnswer("ANIMAL", "Various", loop, tallLoop, "1718278225")
                } else {
                    ArtworkAnswer("Hua Main", "Pritam, Raghav Chaitanya & Manoj Muntashir", albumId = "1727144163")
                }
            }

            assertThat(repository.loopFor(recommended)).isEqualTo(AnimatedLoop(loop, tallLoop))

            assertThat(requests.first()["a"]).isEqualTo("Raghav Chaitanya")
            assertThat(catalogSearches.single().first).isEqualTo("Hua Main Raghav Chaitanya")
        }

    @Test
    fun `a search row's Unknown Album is not asked about as an album`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift", loop) }

            repository.loopFor(antiHero.copy(album = "Unknown Album"))

            assertThat(requests.single()).doesNotContainKey("al")
            assertThat(cache.entries.keys.single()).endsWith("|anti hero")
        }

    @Test
    fun `a song with a loop never searches for other releases`() =
        runTest {
            repository.loopFor(antiHero)

            assertThat(catalogSearches).isEmpty()
        }

    @Test
    fun `a failed release search is not saved as a miss`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift") }
            catalogAnswer = { throw IOException("refused") }

            runCatching { repository.loopFor(antiHero) }

            assertThat(cache.entries).isEmpty()
        }

    @Test
    fun `no release with a loop is saved as a miss and not asked about again`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift") }

            assertThat(repository.loopFor(antiHero)).isNull()
            repository.loopFor(antiHero)

            assertThat(catalogSearches).hasSize(1)
        }

    private val besharamRangVideo =
        MusicTrack(
            videoId = "huxhqphtDrM",
            title = "Besharam Rang",
            artist = "Shilpa Rao",
            thumbnailUrl = "",
            duration = 194,
            isVideoSong = true,
            artists = listOf(MusicArtist("Shilpa Rao"), MusicArtist("Caralisa Monteiro"), MusicArtist("Vishal Dadlani")),
        )
    private val besharamRangSong =
        SongItem(
            id = "Uo_OSlQZlgY",
            title = "Besharam Rang (From \"Pathaan\")",
            artists = listOf(Artist("Shilpa Rao", null), Artist("Vishal-Shekhar", null), Artist("Caralisa Monteiro", null)),
            album = Album("Pathaan", "pathaan"),
            duration = 259,
            musicVideoType = MUSIC_VIDEO_TYPE_ATV,
            thumbnail = "",
        )

    /** The service as it answered live: no album gets a compilation without a loop, the film's album has both loops. */
    private fun besharamRangService(params: Map<String, String>): ArtworkAnswer =
        if (params["al"] == "Pathaan") {
            ArtworkAnswer(params["s"], "Vishal & Shekhar, Shilpa Rao, Caralisa Monteiro", loop, tallLoop)
        } else {
            ArtworkAnswer("Besharam Rang", "Vishal & Shekhar, Shilpa Rao, Caralisa Monteiro")
        }

    @Test
    fun `a video row with no album takes the loop of its song version's album`() =
        runTest {
            answer = ::besharamRangService
            searchAnswer = { listOf(besharamRangSong) }

            assertThat(repository.loopFor(besharamRangVideo)).isEqualTo(AnimatedLoop(loop, tallLoop))

            assertThat(searches).containsExactly("Besharam Rang Shilpa Rao")
            assertThat(requests.last())
                .containsExactly(
                    "s",
                    "Besharam Rang (From \"Pathaan\")",
                    "a",
                    "Shilpa Rao",
                    "al",
                    "Pathaan",
                    "d",
                    "259",
                    "storefront",
                    "us",
                )
        }

    @Test
    fun `the song version's answer is kept, so one row searches once`() =
        runTest {
            answer = ::besharamRangService
            searchAnswer = { listOf(besharamRangSong) }

            repository.loopFor(besharamRangVideo)
            val requestsAfterFirst = requests.size
            assertThat(repository.loopFor(besharamRangVideo)).isEqualTo(AnimatedLoop(loop, tallLoop))

            assertThat(searches).hasSize(1)
            assertThat(requests).hasSize(requestsAfterFirst)
        }

    @Test
    fun `a video row with no song version is a miss, kept for days`() =
        runTest {
            answer = ::besharamRangService

            assertThat(repository.loopFor(besharamRangVideo)).isNull()
            repository.loopFor(besharamRangVideo)
            assertThat(searches).hasSize(1)

            clock += 4L * 24 * 60 * 60 * 1000
            repository.loopFor(besharamRangVideo)
            assertThat(searches).hasSize(2)
        }

    @Test
    fun `a failed search is not kept as a miss`() =
        runTest {
            answer = ::besharamRangService
            searchAnswer = { throw IOException("no network") }
            runCatching { repository.loopFor(besharamRangVideo) }
            assertThat(cache.entries).isEmpty()

            searchAnswer = { listOf(besharamRangSong) }
            assertThat(repository.loopFor(besharamRangVideo)).isEqualTo(AnimatedLoop(loop, tallLoop))
        }

    @Test
    fun `a service failure on the song version is not kept as a miss`() =
        runTest {
            searchAnswer = { listOf(besharamRangSong) }
            answer = { params -> if (params["al"] == "Pathaan") throw IOException("503") else besharamRangService(params) }

            assertThat(runCatching { repository.loopFor(besharamRangVideo) }.isFailure).isTrue()
            assertThat(cache.entries).isEmpty()
        }

    @Test
    fun `a song row with an album never searches, loop or none`() =
        runTest {
            val albumVersion =
                besharamRangVideo.copy(videoId = "Uo_OSlQZlgY", title = besharamRangSong.title, album = "Pathaan", duration = 259)
            val gehraHua =
                MusicTrack(
                    videoId = "i1o1p_DD6TU",
                    title = "Gehra Hua (From \"Dhurandhar\")",
                    artist = "Shashwat Sachdev",
                    thumbnailUrl = "",
                    duration = 363,
                    album = "Gehra Hua (From \"Dhurandhar\")",
                    artists = listOf(MusicArtist("Shashwat Sachdev"), MusicArtist("Arijit Singh")),
                )

            answer = ::besharamRangService
            assertThat(repository.loopFor(albumVersion)).isEqualTo(AnimatedLoop(loop, tallLoop))
            answer = { ArtworkAnswer("Gehra Hua (From \"Dhurandhar\")", "Shashwat Sachdev, Arijit Singh, Irshad Kamil", loop, tallLoop) }
            assertThat(repository.loopFor(gehraHua)).isEqualTo(AnimatedLoop(loop, tallLoop))
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift") }
            assertThat(repository.loopFor(antiHero)).isNull()

            assertThat(searches).isEmpty()
        }

    @Test
    fun `a row with no album whose answer already has a loop does not search`() =
        runTest {
            answer = { ArtworkAnswer("Besharam Rang", "Shilpa Rao", loop) }

            assertThat(repository.loopFor(besharamRangVideo)?.square).isEqualTo(loop)
            assertThat(searches).isEmpty()
        }

    @Test
    fun `the artist channel's Topic suffix is not sent`() {
        val queries = AnimatedArtworkLookup.queries(antiHero.copy(artists = emptyList(), artist = "Taylor Swift - Topic"))

        assertThat(queries.map { it.artist }.distinct()).containsExactly("Taylor Swift")
    }

    @Test
    fun `a canvas is asked for by the song's title, artist, album and length`() =
        runTest {
            val canvas = repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))

            assertThat(canvas?.isCanvas).isTrue()
            assertThat(canvas?.urlFor(tallSpace = false)).isEqualTo(canvasUrl)
            assertThat(canvas?.urlFor(tallSpace = true)).isEqualTo(canvasUrl)
            assertThat(canvasRequests.single()).containsExactly("s", "Anti-Hero", "a", "Taylor Swift", "al", "Midnights", "d", "201")
            assertThat(requests).isEmpty()
        }

    @Test
    fun `a canvas is kept per song, not per album`() =
        runTest {
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            repository.loopFor(antiHero.copy(videoId = "b"), listOf(ArtworkSource.SPOTIFY_CANVAS))
            repository.loopFor(antiHero.copy(videoId = "c", title = "Lavender Haze"), listOf(ArtworkSource.SPOTIFY_CANVAS))

            assertThat(canvasRequests.map { it["s"] }).containsExactly("Anti-Hero", "Lavender Haze").inOrder()
        }

    @Test
    fun `another version of the song without a canvas does not hide this one's`() =
        runTest {
            canvasAnswer = ::versionCanvas

            assertThat(repository.loopFor(powerBallad, listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()
            assertThat(repository.loopFor(zaraSa, listOf(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
            assertThat(canvasRequests.map { it["s"] }).containsExactly(powerBallad.title, zaraSa.title).inOrder()
        }

    @Test
    fun `a canvas is not shown on another version of the song`() =
        runTest {
            canvasAnswer = ::versionCanvas

            assertThat(repository.loopFor(zaraSa, listOf(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
            assertThat(repository.loopFor(powerBallad, listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()
        }

    @Test
    fun `a song with no canvas or no match is remembered as none`() =
        runTest {
            canvasAnswer = { CanvasAnswer(trackId = "39LLxExYz6ewLAcYrzQQyP", videoUrl = null) }
            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()
            canvasAnswer = { CanvasAnswer(error = "No matching track") }
            assertThat(repository.loopFor(antiHero.copy(title = "Lavender Haze"), listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()

            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            assertThat(canvasRequests).hasSize(2)
        }

    @Test
    fun `a song with no canvas is asked about again after a day`() =
        runTest {
            canvasAnswer = { CanvasAnswer(error = "No matching track") }
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            clock += 23L * 60 * 60 * 1000
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            assertThat(canvasRequests).hasSize(1)

            clock += 60L * 60 * 1000
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            assertThat(canvasRequests).hasSize(2)
        }

    @Test
    fun `a canvas that is not an https link is not played`() =
        runTest {
            canvasAnswer = { CanvasAnswer("39LLxExYz6ewLAcYrzQQyP", "http://canvaz.scdn.co/a.mp4") }

            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()
        }

    @Test
    fun `a failed canvas lookup is not kept`() =
        runTest {
            canvasAnswer = { throw IOException("503") }
            assertThat(runCatching { repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS)) }.isFailure).isTrue()

            canvasAnswer = { CanvasAnswer("39LLxExYz6ewLAcYrzQQyP", canvasUrl) }
            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
        }

    @Test
    fun `both takes the album loop first and never asks for a canvas when there is one`() =
        runTest {
            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isFalse()
            assertThat(canvasRequests).isEmpty()
        }

    @Test
    fun `both falls back to the canvas when the album has no loop`() =
        runTest {
            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift") }

            assertThat(
                repository.loopFor(antiHero, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.SPOTIFY_CANVAS))?.urlFor(tallSpace = false),
            ).isEqualTo(canvasUrl)
            assertThat(canvasRequests).hasSize(1)
        }

    @Test
    fun `forgetting a song drops its canvas too`() =
        runTest {
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            repository.forget(antiHero)
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))

            assertThat(canvasRequests).hasSize(2)
        }

    @Test
    fun `a music video with no canvas match asks again as its song version`() =
        runTest {
            val video = antiHero.copy(album = "", duration = 308)
            searchAnswer = {
                listOf(
                    SongItem(
                        id = "song",
                        title = "Anti-Hero",
                        artists = listOf(Artist("Taylor Swift", "ts")),
                        album = Album("Midnights", "m"),
                        duration = 201,
                        thumbnail = "",
                        musicVideoType = MUSIC_VIDEO_TYPE_ATV,
                    ),
                )
            }
            canvasAnswer =
                { params ->
                    if (params["d"] ==
                        "201"
                    ) {
                        CanvasAnswer("0V3wPSX9ygBnCm8psDIegu", canvasUrl)
                    } else {
                        CanvasAnswer(error = "No matching tracks found")
                    }
                }

            assertThat(repository.loopFor(video, listOf(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
            assertThat(canvasRequests.map { it["d"] }).containsExactly("308", "201").inOrder()

            val searched = ArtworkPick("Anti-Hero", words = ArtworkWords("Anti-Hero", "Taylor Swift"))
            canvasRequests.clear()
            assertThat(repository.loopFor(video, choice = ArtworkChoice(ArtworkSource.SPOTIFY_CANVAS, searched))?.isCanvas).isTrue()
            assertThat(canvasRequests.map { it["d"] }).containsExactly("308", "201").inOrder()
            assertThat(canvasRequests.last()["al"]).isEqualTo("Midnights")
        }

    @Test
    fun `a matched song with no canvas is not asked about again as another version`() =
        runTest {
            canvasAnswer = { CanvasAnswer(trackId = "0V3wPSX9ygBnCm8psDIegu") }

            assertThat(repository.loopFor(antiHero.copy(album = ""), listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()
            assertThat(canvasRequests).hasSize(1)
            assertThat(searches).isEmpty()
        }

    @Test
    fun `both with the canvas first never asks for the album loop when there is a canvas`() =
        runTest {
            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS, ArtworkSource.APPLE_MUSIC))?.isCanvas).isTrue()
            assertThat(requests).isEmpty()
        }

    @Test
    fun `both with the canvas first falls back to the album loop when the song has no canvas`() =
        runTest {
            canvasAnswer = { CanvasAnswer(error = "No matching track") }

            assertThat(
                repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS, ArtworkSource.APPLE_MUSIC))?.urlFor(tallSpace = false),
            ).isEqualTo(loop)
            assertThat(canvasRequests).hasSize(1)
        }

    @Test
    fun `both still asks the canvas when the album service fails`() =
        runTest {
            answer = { throw IOException("503") }

            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
        }

    @Test
    fun `both with the canvas first still asks the album when the canvas service fails`() =
        runTest {
            canvasAnswer = { throw IOException("503") }

            assertThat(
                repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS, ArtworkSource.APPLE_MUSIC))?.urlFor(tallSpace = false),
            ).isEqualTo(loop)
        }

    @Test
    fun `both fails when one service fails and the other has no loop, so it is asked again`() =
        runTest {
            answer = { throw IOException("503") }
            canvasAnswer = { CanvasAnswer(error = "No matching track") }

            assertThat(
                runCatching { repository.loopFor(antiHero, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.SPOTIFY_CANVAS)) }.isFailure,
            ).isTrue()
        }

    private val tereBina =
        MusicTrack(
            videoId = "sG0ILcsWp0Y",
            title = "Tere Bina",
            artist = "Arijit Singh & Aakanksha Sharma",
            thumbnailUrl = "",
            duration = 0,
            album = "1921",
            artists = listOf(MusicArtist("Arijit Singh"), MusicArtist("Aakanksha Sharma")),
        )
    private val tereBinaSong =
        SongItem(
            id = "sG0ILcsWp0Y",
            title = "Tere Bina",
            artists = listOf(Artist("Arijit Singh", null), Artist("Aakanksha Sharma", null)),
            album = Album("1921", "1921"),
            duration = 252,
            musicVideoType = MUSIC_VIDEO_TYPE_ATV,
            thumbnail = "",
        )

    /** The Canvas service as it answered live for Tere Bina: no match without the length, a Canvas with it. */
    private fun tereBinaCanvas(params: Map<String, String>): CanvasAnswer =
        if (params["d"] == "252") CanvasAnswer("1AejLhx259Cv7TXPZek9wR", canvasUrl) else CanvasAnswer(error = "No matching tracks found")

    @Test
    fun `a row without a length takes it from the song's own row before the canvas is asked`() =
        runTest {
            searchAnswer = { listOf(tereBinaSong) }
            canvasAnswer = ::tereBinaCanvas

            assertThat(repository.loopFor(tereBina, listOf(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()

            assertThat(searches).containsExactly("Tere Bina Arijit Singh")
            assertThat(canvasRequests.single()).containsExactly("s", "Tere Bina", "a", "Arijit Singh", "al", "1921", "d", "252")
        }

    @Test
    fun `a canvas miss asked without a length is not kept, so the song is asked again`() =
        runTest {
            canvasAnswer = ::tereBinaCanvas

            assertThat(repository.loopFor(tereBina, listOf(ArtworkSource.SPOTIFY_CANVAS))).isNull()
            assertThat(cache.entries).isEmpty()

            searchAnswer = { listOf(tereBinaSong) }
            assertThat(repository.loopFor(tereBina, listOf(ArtworkSource.SPOTIFY_CANVAS))?.isCanvas).isTrue()
        }

    @Test
    fun `a canvas miss asked with a length is kept`() =
        runTest {
            canvasAnswer = { CanvasAnswer(error = "No matching tracks found") }

            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS))

            assertThat(canvasRequests).hasSize(1)
        }

    @Test
    fun `a row with a length never searches for one`() =
        runTest {
            repository.loopFor(antiHero, listOf(ArtworkSource.SPOTIFY_CANVAS, ArtworkSource.APPLE_MUSIC))

            assertThat(searches).isEmpty()
        }

    @Test
    fun `a song row with no length gives no length`() {
        assertThat(AnimatedArtworkLookup.withLength(tereBina, listOf(tereBinaSong.copy(duration = null)))).isNull()
        assertThat(AnimatedArtworkLookup.withLength(tereBina.copy(album = ""), listOf(tereBinaSong))?.album).isEqualTo("1921")
    }

    @Test
    fun `a miss saved before missing lengths were looked up is asked again`() {
        assertThat(decodeCachedLoop("42|miss")).isNull()
        assertThat(decodeCachedLoop(CachedLoop(null, 42L).encoded())).isEqualTo(CachedLoop(null, 42L))
    }

    @Test
    fun `the music video comes after the artwork service, only when asked for and only on a miss`() =
        runTest {
            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.MUSIC_VIDEO))?.square).isEqualTo(loop)
            assertThat(musicVideoAsks).isEmpty()

            answer = { ArtworkAnswer("Anti-Hero", "Taylor Swift") }
            canvasAnswer = { CanvasAnswer("39LLxExYz6ewLAcYrzQQyP", null) }
            val lonely = antiHero.copy(videoId = "b", title = "Lavender Haze", album = "Lavender Haze")
            assertThat(repository.loopFor(lonely, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.SPOTIFY_CANVAS))).isNull()
            assertThat(musicVideoAsks).isEmpty()

            val other = antiHero.copy(videoId = "c", title = "Karma", album = "Karma")
            assertThat(
                repository.loopFor(other, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.SPOTIFY_CANVAS, ArtworkSource.MUSIC_VIDEO)),
            ).isEqualTo(musicVideo)
            assertThat(musicVideoAsks).containsExactly("c")
        }

    @Test
    fun `a service that could not answer still leaves the music video to try`() =
        runTest {
            answer = { throw IOException("503") }

            assertThat(repository.loopFor(antiHero, listOf(ArtworkSource.APPLE_MUSIC, ArtworkSource.MUSIC_VIDEO))).isEqualTo(musicVideo)
        }
}
