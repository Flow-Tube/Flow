package io.github.aedev.flow.ui.screens.player

import androidx.lifecycle.viewModelScope
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.VideoDelayPreferences
import io.github.aedev.flow.data.local.VideoDelaySettings
import io.github.aedev.flow.player.renderer.VideoDelay
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoDelayViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val timing = MutableStateFlow(VideoDelaySettings(-137))
    private val menu = MutableStateFlow(false)
    private val button = MutableStateFlow(true)
    private val preferences = mockk<VideoDelayPreferences>(relaxUnitFun = true)
    private val delay = mockk<VideoDelay>(relaxUnitFun = true)
    private lateinit var viewModel: VideoDelayViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        every { preferences.timing } returns timing
        every { preferences.showInMenu } returns menu
        every { preferences.showButton } returns button
        viewModel = VideoDelayViewModel(preferences, delay)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `player and sheet share a subscription and follow independent shortcuts`() =
        runTest(dispatcher) {
            val controls = viewModel.uiState.launchIn(backgroundScope)
            val sheet = viewModel.uiState.launchIn(backgroundScope)
            runCurrent()
            assertThat(timing.subscriptionCount.value).isEqualTo(1)
            assertThat(viewModel.uiState.value.showButton).isTrue()
            assertThat(viewModel.uiState.value.menuDelayMs).isNull()

            menu.value = true
            button.value = false
            runCurrent()
            assertThat(viewModel.uiState.value.menuDelayMs).isEqualTo(-137)
            assertThat(viewModel.uiState.value.showButton).isFalse()
            controls.cancel()
            timing.value = VideoDelaySettings(275, bluetoothOnly = false)
            runCurrent()
            assertThat(viewModel.uiState.value.menuDelayMs).isEqualTo(275)
            assertThat(viewModel.uiState.value.timing).isEqualTo(VideoDelaySettings(275, bluetoothOnly = false))

            sheet.cancel()
            advanceTimeBy(5_001)
            assertThat(timing.subscriptionCount.value).isEqualTo(0)
            assertThat(viewModel.uiState.value.timing).isNull()
        }

    @Test
    fun `preview does not write and commit preserves the exact delay`() =
        runTest(dispatcher) {
            viewModel.preview(137)
            runCurrent()
            verify { delay.preview(137) }
            coVerify(exactly = 0) { preferences.setDelayMs(any()) }

            viewModel.commit(137)
            viewModel.setBluetoothOnly(false)
            runCurrent()
            coVerify(exactly = 1) { preferences.setDelayMs(137) }
            coVerify(exactly = 1) { preferences.setBluetoothOnly(false) }
            verify(exactly = 1) { delay.finishPreview(137) }
        }

    @Test
    fun `cancelling a pending save releases its preview`() =
        runTest(dispatcher) {
            coEvery { preferences.setDelayMs(275) } coAnswers { awaitCancellation() }
            viewModel.preview(275)
            viewModel.commit(275)
            runCurrent()
            verify(exactly = 0) { delay.finishPreview(any()) }
            viewModel.viewModelScope.cancel()
            runCurrent()
            verify(exactly = 1) { delay.finishPreview(275) }
        }
}
