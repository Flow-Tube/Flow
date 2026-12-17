package io.github.aedev.flow.ui.screens.recognition

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recognition.MusicRecognitionRepository
import io.github.aedev.flow.data.recognition.RecognitionHistoryRepository
import io.github.aedev.flow.data.recognition.RecognitionResult
import io.github.aedev.flow.data.recognition.RecognitionStatus
import io.github.aedev.flow.data.recognition.RecognizedTrackResolver
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecognitionViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val status = MutableStateFlow<RecognitionStatus>(RecognitionStatus.Ready)
    private val recognition: MusicRecognitionRepository =
        mockk(relaxed = true) {
            every { status } returns this@RecognitionViewModelTest.status
            every { micLevel } returns MutableStateFlow(0f)
        }
    private val history: RecognitionHistoryRepository = mockk(relaxed = true)
    private val resolver: RecognizedTrackResolver = mockk()
    private val match = RecognitionResult(trackId = "1", title = "Salt Line", artist = "Harbour Lights")
    private val song = MusicTrack(videoId = "song", title = "Salt Line", artist = "Harbour Lights", thumbnailUrl = "", duration = 200)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        coEvery { history.save(any()) } returns 7L
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a match shows at once while its track is looked up`() =
        runTest(testDispatcher) {
            val lookup = CompletableDeferred<MusicTrack?>()
            coEvery { resolver.resolve(match) } coAnswers { lookup.await() }
            val viewModel = RecognitionViewModel(recognition, history, resolver)
            backgroundScope.launch { viewModel.screenState.collect {} }

            status.value = RecognitionStatus.Success(match)
            viewModel.onRecognized(match)
            advanceUntilIdle()

            assertThat(viewModel.screenState.value).isEqualTo(RecognitionScreenState.Found(match, null, lookingUp = true))
            coVerify(exactly = 1) { history.save(match) }

            lookup.complete(song)
            advanceUntilIdle()

            assertThat(viewModel.screenState.value).isEqualTo(RecognitionScreenState.Found(match, song))
            coVerifyOrder {
                history.save(match)
                resolver.resolve(match)
                history.setVideoId(7L, "song")
            }
        }

    @Test
    fun `a match with no track found ends on search and keeps the saved row as it is`() =
        runTest(testDispatcher) {
            coEvery { resolver.resolve(match) } returns null
            val viewModel = RecognitionViewModel(recognition, history, resolver)
            backgroundScope.launch { viewModel.screenState.collect {} }

            status.value = RecognitionStatus.Success(match)
            viewModel.onRecognized(match)
            advanceUntilIdle()

            assertThat(viewModel.screenState.value).isEqualTo(RecognitionScreenState.Found(match, null))
            coVerify(exactly = 0) { history.setVideoId(any(), any()) }
        }

    @Test
    fun `the same match is saved once`() =
        runTest(testDispatcher) {
            coEvery { resolver.resolve(match) } returns song
            val viewModel = RecognitionViewModel(recognition, history, resolver)

            viewModel.onRecognized(match)
            viewModel.onRecognized(match)
            advanceUntilIdle()

            coVerify(exactly = 1) { history.save(match) }
            coVerify(exactly = 1) { resolver.resolve(match) }
        }
}
