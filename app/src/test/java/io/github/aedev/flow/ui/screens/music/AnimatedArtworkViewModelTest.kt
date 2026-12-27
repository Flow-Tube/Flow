package io.github.aedev.flow.ui.screens.music

import android.content.Context
import androidx.media3.common.PlaybackException
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.music.artwork.AnimatedArtworkRepository
import io.github.aedev.flow.data.music.artwork.AnimatedLoop
import io.github.aedev.flow.data.music.artwork.ArtworkChoice
import io.github.aedev.flow.data.music.artwork.ArtworkChoiceStore
import io.github.aedev.flow.data.music.artwork.ArtworkLoopQuality
import io.github.aedev.flow.data.music.artwork.ArtworkSource
import io.github.aedev.flow.data.music.artwork.ArtworkSourceOrder
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.utils.NetworkState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AnimatedArtworkViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val repository: AnimatedArtworkRepository = mockk(relaxed = true)
    private val wifiOnly = MutableStateFlow(false)
    private val preferences: PlayerPreferences =
        mockk(relaxed = true) {
            every { animatedArtwork } returns flowOf(true)
            every { animatedArtworkWifiOnly } returns wifiOnly
            every { animatedArtworkSources } returns flowOf(ArtworkSourceOrder.Default)
            every { animatedArtworkQuality } returns flowOf(ArtworkLoopQuality.AUTO)
        }
    private val chosen = MutableStateFlow<ArtworkChoice?>(null)
    private val choices: ArtworkChoiceStore =
        mockk {
            every { choiceFor(any()) } returns chosen
            coEvery { choose(any(), any()) } answers { chosen.value = secondArg() }
        }
    private val song = MusicTrack(videoId = "song", title = "Salt Line", artist = "Harbour Lights", thumbnailUrl = "", duration = 200)
    private val other = song.copy(videoId = "other", title = "Tide Table")
    private val found = AnimatedLoop("https://example.org/loop.m3u8", null)

    private fun viewModel() =
        AnimatedArtworkViewModel(mockk<Context>(relaxed = true), repository, preferences, choices, mockk(relaxed = true))

    private fun AnimatedArtworkViewModel.shownUrl(videoId: String) = loop.value?.videoFor(videoId, tallSpace = false)?.url

    private fun advanceTo(ms: Long) {
        testDispatcher.scheduler.advanceTimeBy(ms - testDispatcher.scheduler.currentTime)
        testDispatcher.scheduler.runCurrent()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(NetworkState)
        every { NetworkState.isOnWifi(any()) } returns true
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun `a choice is saved and looked up at once, and says when it finds nothing`() {
        val still = ArtworkChoice(source = null)
        coEvery { repository.loopFor(song) } returns found
        coEvery { repository.loopFor(song, choice = still) } returns null
        val viewModel = viewModel()
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(1)
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)

        viewModel.choose(song, still)
        advanceTo(2)
        assertThat(viewModel.loop.value).isNull()
        assertThat(viewModel.nothingFoundFor.value).isEqualTo("song")

        viewModel.choose(song, null)
        advanceTo(3)
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)
        assertThat(viewModel.nothingFoundFor.value).isNull()
    }

    @Test
    fun `a choice for a song that no longer plays is saved without touching the one that does`() {
        coEvery { repository.loopFor(other) } returns found
        val viewModel = viewModel()
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        viewModel.load(other, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(1)

        viewModel.choose(song, ArtworkChoice(source = null))
        advanceTo(2)

        coVerify(exactly = 1) { choices.choose("song", ArtworkChoice(source = null)) }
        assertThat(viewModel.shownUrl("other")).isEqualTo(found.square)
        coVerify(exactly = 1) { repository.loopFor(other) }
    }

    @Test
    fun `a failed lookup is tried again at 20 s and shows the loop it finds`() {
        coEvery { repository.loopFor(song) } throws IOException("503") andThen found
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(19_999)
        coVerify(exactly = 1) { repository.loopFor(song) }
        assertThat(viewModel.loop.value).isNull()

        advanceTo(20_000)
        coVerify(exactly = 2) { repository.loopFor(song) }
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)
    }

    @Test
    fun `a song that keeps failing is tried at 20 s and 60 s, then left alone`() {
        coEvery { repository.loopFor(song) } throws IOException("503")
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(59_999)
        coVerify(exactly = 2) { repository.loopFor(song) }

        advanceTo(60_000)
        coVerify(exactly = 3) { repository.loopFor(song) }

        advanceTo(3_600_000)
        coVerify(exactly = 3) { repository.loopFor(song) }
    }

    @Test
    fun `after the last try, showing the song again asks once more`() {
        coEvery { repository.loopFor(song) } throws IOException("503")
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(60_000)
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 4) { repository.loopFor(song) }
    }

    @Test
    fun `an answer, loop or none, is not tried again`() {
        coEvery { repository.loopFor(song) } returns null
        coEvery { repository.loopFor(other) } returns found
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(100_000)
        viewModel.load(other, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(200_000)

        coVerify(exactly = 1) { repository.loopFor(song) }
        coVerify(exactly = 1) { repository.loopFor(other) }
    }

    @Test
    fun `a new song cancels the old song's retry`() {
        coEvery { repository.loopFor(song) } throws IOException("503")
        coEvery { repository.loopFor(other) } returns found
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(10_000)
        viewModel.load(other, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(100_000)

        coVerify(exactly = 1) { repository.loopFor(song) }
        assertThat(viewModel.shownUrl("other")).isEqualTo(found.square)
    }

    @Test
    fun `hiding the song cancels its retry, and showing it again starts over`() {
        coEvery { repository.loopFor(song) } throws IOException("503") andThen found
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(10_000)
        viewModel.stopLookup()
        advanceTo(100_000)
        coVerify(exactly = 1) { repository.loopFor(song) }

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        testDispatcher.scheduler.runCurrent()
        coVerify(exactly = 2) { repository.loopFor(song) }
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)
    }

    @Test
    fun `hiding the song keeps a loop it already found`() {
        coEvery { repository.loopFor(song) } returns found
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        testDispatcher.scheduler.runCurrent()
        viewModel.stopLookup()
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        testDispatcher.scheduler.runCurrent()

        coVerify(exactly = 1) { repository.loopFor(song) }
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)
    }

    @Test
    fun `Wi-Fi only stops the first lookup and any retry`() {
        wifiOnly.value = true
        every { NetworkState.isOnWifi(any()) } returns false
        val viewModel = viewModel()
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(100_000)
        coVerify(exactly = 0) { repository.loopFor(any()) }

        coEvery { repository.loopFor(song) } throws IOException("503")
        every { NetworkState.isOnWifi(any()) } returns true
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        testDispatcher.scheduler.runCurrent()
        coVerify(exactly = 1) { repository.loopFor(song) }

        every { NetworkState.isOnWifi(any()) } returns false
        testDispatcher.scheduler.advanceTimeBy(100_000)
        testDispatcher.scheduler.runCurrent()
        coVerify(exactly = 1) { repository.loopFor(song) }
    }

    @Test
    fun `switching the source asks again for the same song`() {
        coEvery { repository.loopFor(song, any()) } returns found
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        viewModel.load(song, listOf(ArtworkSource.SPOTIFY_CANVAS))
        advanceTo(0)

        coVerify(exactly = 1) { repository.loopFor(song, listOf(ArtworkSource.APPLE_MUSIC)) }
        coVerify(exactly = 1) { repository.loopFor(song, listOf(ArtworkSource.SPOTIFY_CANVAS)) }
    }

    @Test
    fun `turning it back on from the player asks again about a song that showed no loop`() {
        coEvery { repository.loopFor(song) } returns null
        val enabled = MutableStateFlow(true)
        every { preferences.animatedArtwork } returns enabled
        coEvery { preferences.setAnimatedArtwork(any()) } coAnswers { enabled.value = firstArg() }
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)
        viewModel.toggleFromPlayer()
        advanceTo(0)
        viewModel.toggleFromPlayer()
        advanceTo(0)
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)

        coVerify(exactly = 1) { repository.forget(song) }
        coVerify(exactly = 2) { repository.loopFor(song) }
    }

    @Test
    fun `turning it back on keeps a loop that was showing`() {
        coEvery { repository.loopFor(song) } returns found
        val enabled = MutableStateFlow(true)
        every { preferences.animatedArtwork } returns enabled
        coEvery { preferences.setAnimatedArtwork(any()) } coAnswers { enabled.value = firstArg() }
        val viewModel = viewModel()

        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)
        viewModel.toggleFromPlayer()
        advanceTo(0)
        viewModel.toggleFromPlayer()
        advanceTo(0)
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)

        coVerify(exactly = 0) { repository.forget(any(), any()) }
        coVerify(exactly = 1) { repository.loopFor(song) }
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)
    }

    @Test
    fun `a loop cut off by the network plays again once after 10 s, then is dropped`() {
        coEvery { repository.loopFor(song) } returns found
        val viewModel = viewModel()
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)

        viewModel.onLoopFailed(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
        assertThat(viewModel.loop.value).isNull()
        advanceTo(9_999)
        assertThat(viewModel.loop.value).isNull()
        advanceTo(10_000)
        assertThat(viewModel.shownUrl("song")).isEqualTo(found.square)
        coVerify(exactly = 0) { repository.forget(any(), any()) }

        viewModel.onLoopFailed(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)
        advanceTo(60_000)
        assertThat(viewModel.loop.value).isNull()
        coVerify(exactly = 1) { repository.forget(song) }
    }

    @Test
    fun `a loop the server refuses or that will not decode is dropped at once`() {
        coEvery { repository.loopFor(song) } returns found
        val viewModel = viewModel()
        viewModel.load(song, listOf(ArtworkSource.APPLE_MUSIC))
        advanceTo(0)

        viewModel.onLoopFailed(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS)
        advanceTo(60_000)

        assertThat(viewModel.loop.value).isNull()
        coVerify(exactly = 1) { repository.forget(song) }
    }
}
