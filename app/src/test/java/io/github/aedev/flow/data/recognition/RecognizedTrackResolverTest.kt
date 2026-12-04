package io.github.aedev.flow.data.recognition

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.YtMusicMatcher
import io.github.aedev.flow.data.music.model.MusicTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RecognizedTrackResolverTest {
    private val matcher = mockk<YtMusicMatcher>()
    private val resolver = RecognizedTrackResolver(matcher)
    private val result = RecognitionResult(trackId = "1", title = "Housewife", artist = "Tate McRae", coverArtUrl = "cover")
    private val matched = MusicTrack(videoId = "matched", title = "Housewife", artist = "Tate McRae", thumbnailUrl = "", duration = 180)

    @Test
    fun `shazam's youtube id plays without a search`() =
        runTest {
            val track = resolver.resolve(result.copy(youtubeVideoId = "shazam"))

            assertThat(track?.videoId).isEqualTo("shazam")
            assertThat(track?.thumbnailUrl).isEqualTo("cover")
            coVerify(exactly = 0) { matcher.find(any(), any(), any(), any()) }
        }

    @Test
    fun `without an id the song is matched by title and artist, videos included`() =
        runTest {
            coEvery { matcher.find("Tate McRae", "Housewife", true, true) } returns matched

            assertThat(resolver.resolve(result)).isEqualTo(matched)
        }

    @Test
    fun `a blank id counts as missing`() =
        runTest {
            coEvery { matcher.find(any(), any(), any(), any()) } returns matched

            assertThat(resolver.resolve(result.copy(youtubeVideoId = " "))?.videoId).isEqualTo("matched")
        }

    @Test
    fun `no match resolves to nothing`() =
        runTest {
            coEvery { matcher.find(any(), any(), any(), any()) } returns null

            assertThat(resolver.resolve(result)).isNull()
        }

    @Test
    fun `a slow search gives up`() =
        runTest {
            coEvery { matcher.find(any(), any(), any(), any()) } coAnswers { awaitCancellation() }

            assertThat(resolver.resolve(result)).isNull()
        }

    @Test
    fun `a result without an artist is not searched`() =
        runTest {
            assertThat(resolver.resolve(result.copy(artist = ""))).isNull()
            coVerify(exactly = 0) { matcher.find(any(), any(), any(), any()) }
        }
}
