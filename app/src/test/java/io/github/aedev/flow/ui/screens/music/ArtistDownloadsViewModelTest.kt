package io.github.aedev.flow.ui.screens.music

import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.data.video.DownloadBatch
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistDownloadsViewModelTest {
    private val batches = MutableStateFlow<Map<String, DownloadBatch>>(emptyMap())
    private val queuer = mockk<BackgroundDownloadQueuer>(relaxed = true).also { every { it.batches } returns batches }
    private val viewModels = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
    }

    private fun viewModel() = ArtistDownloadsViewModel(queuer).also { viewModels.put("artist_${viewModels.keys().size}", it) }

    private fun track(id: String) = MusicTrack(videoId = id, title = id, artist = "Artist", thumbnailUrl = "t", duration = 200)

    @Test
    fun `queues only the songs not already downloaded`() =
        runTest {
            val queued = slot<List<MusicTrack>>()
            every { queuer.queueSongs(any(), capture(queued)) } returns Unit
            val vm = viewModel()

            vm.downloadTopSongs("UC1", listOf(track("a"), track("b"), track("a"), track("c")), downloadedIds = setOf("b"))

            verify { queuer.queueSongs("artist:UC1:top", any()) }
            assertThat(queued.captured.map { it.videoId }).containsExactly("a", "c").inOrder()
            assertThat(vm.messages.first().pluralRes).isEqualTo(R.plurals.songs_downloading)
        }

    @Test
    fun `says nothing is new when every song is already downloaded`() =
        runTest {
            val vm = viewModel()

            vm.downloadTopSongs("UC1", listOf(track("a")), downloadedIds = setOf("a"))

            verify(exactly = 0) { queuer.queueSongs(any(), any()) }
            assertThat(vm.messages.first().stringRes).isEqualTo(R.string.songs_download_nothing_new)
        }

    @Test
    fun `does not start a second batch while one runs`() =
        runTest {
            batches.value = mapOf("artist:UC1:top" to DownloadBatch("artist:UC1:top", total = 3, processed = 1))
            val vm = viewModel()

            vm.downloadTopSongs("UC1", listOf(track("a")), downloadedIds = emptySet())

            verify(exactly = 0) { queuer.queueSongs(any(), any()) }
        }

    @Test
    fun `maps a running artist batch to progress by channel and ignores other batches`() =
        runTest {
            batches.value =
                mapOf(
                    "artist:UC1:top" to DownloadBatch("artist:UC1:top", total = 4, processed = 1),
                    "PL123" to DownloadBatch("PL123", total = 2, processed = 1),
                )
            val vm = viewModel()

            assertThat(vm.progress.first { it.isNotEmpty() }).containsExactly("UC1", 0.25f)
        }

    @Test
    fun `announces a finished batch once and clears it`() =
        runTest {
            val vm = viewModel()
            batches.value = mapOf("artist:UC1:top" to DownloadBatch("artist:UC1:top", total = 2, processed = 2, queued = 2))

            val message = vm.messages.first()

            assertThat(message.pluralRes).isEqualTo(R.plurals.songs_download_queued)
            assertThat(message.count).isEqualTo(2)
            verify { queuer.clearBatch("artist:UC1:top") }
        }
}
