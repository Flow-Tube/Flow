package io.github.aedev.flow.ui.screens.player

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.engagement.VideoEngagement
import io.github.aedev.flow.data.engagement.VideoEngagementUseCase
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.github.aedev.flow.ui.screens.player.state.clearedForNoVideo
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerEngagementControllerTest {
    @Test
    fun `a video closed and opened again shows its like and subscription`() =
        runTest {
            val stored = MutableStateFlow(VideoEngagement(isSubscribed = true, isNotificationEnabled = false, likeState = "LIKED"))
            val engagement = mockk<VideoEngagementUseCase> { every { engagement("video", "channel") } returns stored }
            val state = MutableStateFlow(VideoPlayerUiState())
            val controller = PlayerEngagementController(engagement, backgroundScope, state, richVideoFor = { null })
            controller.observe("channel", "video")
            testScheduler.runCurrent()
            assertThat(state.value.likeState).isEqualTo("LIKED")

            controller.stop()
            state.update { it.clearedForNoVideo() }
            controller.observe("channel", "video")
            testScheduler.runCurrent()

            assertThat(state.value.likeState).isEqualTo("LIKED")
            assertThat(state.value.isSubscribed).isTrue()
        }
}
