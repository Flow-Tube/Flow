package io.github.aedev.flow.ui.screens.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.artwork.AnimatedArtworkRepository
import io.github.aedev.flow.data.music.artwork.AnimatedLoop
import io.github.aedev.flow.data.music.artwork.ArtworkChoice
import io.github.aedev.flow.data.music.artwork.ArtworkPick
import io.github.aedev.flow.data.music.artwork.ArtworkResult
import io.github.aedev.flow.data.music.artwork.ArtworkSearch
import io.github.aedev.flow.data.music.artwork.ArtworkSource
import io.github.aedev.flow.data.music.artwork.ArtworkWords
import io.github.aedev.flow.data.music.model.MusicTrack
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class ArtworkSearchViewModelTest {
    private val song = MusicTrack(videoId = "song", title = "Salt Line", artist = "Harbour Lights", thumbnailUrl = "", duration = 200)
    private val words = ArtworkWords("Salt Line", "Harbour Lights")
    private val release =
        ArtworkResult(ArtworkChoice(ArtworkSource.APPLE_MUSIC, ArtworkPick("Low Water", id = "2")), "Low Water", "Harbour Lights")
    private val search: ArtworkSearch =
        mockk {
            coEvery { search(ArtworkSource.APPLE_MUSIC, song, words) } returns listOf(release)
            coEvery { search(ArtworkSource.SPOTIFY_CANVAS, song, words) } returns emptyList()
            coEvery { search(ArtworkSource.MUSIC_VIDEO, song, words) } throws IOException("503")
        }
    private val repository: AnimatedArtworkRepository = mockk()
    private val viewModel by lazy { ArtworkSearchViewModel(search, repository) }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `opening asks nothing, and one source failing keeps the others' results`() {
        viewModel.open(song)
        coVerify(exactly = 0) { search.search(any(), any(), any()) }

        viewModel.search(song, words)

        val state = viewModel.state.value
        assertThat(state.searching).isEmpty()
        assertThat(state.results).containsExactly(ArtworkSource.APPLE_MUSIC, listOf(release))
        assertThat(state.failed).containsExactly(ArtworkSource.MUSIC_VIDEO)
        coVerify(exactly = 0) { repository.loopFor(any(), any(), any(), any()) }
    }

    @Test
    fun `a result is used only once it is known to have a loop`() {
        val used = mutableListOf<ArtworkChoice>()
        coEvery { repository.loopFor(song, any(), any(), release.choice) } returns null andThenThrows IOException("429") andThen
            AnimatedLoop("https://example.org/loop.m3u8", null)

        viewModel.pick(song, release, used::add)
        assertThat(viewModel.state.value.problems).containsExactly(release.choice, ArtworkPickProblem.NO_LOOP)
        viewModel.pick(song, release, used::add)
        assertThat(viewModel.state.value.problems).containsExactly(release.choice, ArtworkPickProblem.FAILED)
        assertThat(used).isEmpty()

        viewModel.pick(song, release, used::add)
        assertThat(used).containsExactly(release.choice)
        assertThat(viewModel.state.value.problems).isEmpty()
    }

    @Test
    fun `another song starts empty`() {
        viewModel.open(song)
        viewModel.search(song, words)

        viewModel.open(song.copy(videoId = "other"))

        assertThat(viewModel.state.value).isEqualTo(ArtworkSearchState())
    }
}
