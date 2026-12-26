package io.github.aedev.flow.ui.screens.player.effects

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.fakeUiState
import io.github.aedev.flow.ui.screens.player.fakeVideo
import io.github.aedev.flow.ui.screens.player.relaxedVideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.mockk.verify
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A video playing in the background was saved every ten seconds at the position it had when the screen
 * went off, because the screen's copy of the position stops there. It then resumed from that point,
 * however far it had played. These pin which position each save writes.
 */
class WatchProgressPositionTest {
    @Test
    fun `a started screen saves its own position`() {
        assertThat(watchProgressPosition(screenStarted = true, isLive = false, screenPosition = 40_000L, playerPosition = 41_000L))
            .isEqualTo(40_000L)
    }

    @Test
    fun `a stopped screen saves the player's position`() {
        assertThat(watchProgressPosition(screenStarted = false, isLive = false, screenPosition = 40_000L, playerPosition = 900_000L))
            .isEqualTo(900_000L)
    }

    @Test
    fun `a stopped screen with no player keeps what it has`() {
        assertThat(watchProgressPosition(screenStarted = false, isLive = false, screenPosition = 40_000L, playerPosition = null))
            .isEqualTo(40_000L)
    }

    @Test
    fun `a live stream always keeps the screen's measure`() {
        assertThat(watchProgressPosition(screenStarted = false, isLive = true, screenPosition = 40_000L, playerPosition = 900_000L))
            .isEqualTo(40_000L)
    }

    @Test
    fun `a player position before the start is saved as the start`() {
        assertThat(watchProgressPosition(screenStarted = false, isLive = false, screenPosition = 40_000L, playerPosition = -5L))
            .isEqualTo(0L)
    }

    @Test
    fun `a video seeked back in the background is saved where it now is`() {
        assertThat(watchProgressPosition(screenStarted = false, isLive = false, screenPosition = 40_000L, playerPosition = 3_000L))
            .isEqualTo(3_000L)
    }
}

/**
 * The player is only asked while the screen is stopped, which is also when it can be stopped from the
 * notification or move on to the next video with the screen none the wiser.
 */
class PlayerPositionForTest {
    @Test
    fun `a player on this video gives its position`() {
        assertThat(playerPositionFor("a", playerVideoId = "a", playerIdle = false, position = 900_000L)).isEqualTo(900_000L)
    }

    @Test
    fun `a player that moved on to the next video gives nothing`() {
        assertThat(playerPositionFor("a", playerVideoId = "b", playerIdle = false, position = 4_000L)).isNull()
    }

    @Test
    fun `a player that was closed gives nothing, so its zero cannot wipe the saved progress`() {
        assertThat(playerPositionFor("a", playerVideoId = null, playerIdle = true, position = 0L)).isNull()
        assertThat(playerPositionFor("a", playerVideoId = null, playerIdle = false, position = 0L)).isNull()
    }

    @Test
    fun `a stopped or failed player still on this video gives nothing`() {
        assertThat(playerPositionFor("a", playerVideoId = "a", playerIdle = true, position = 0L)).isNull()
    }

    @Test
    fun `a video that played to its end in the background is saved at the end`() {
        assertThat(playerPositionFor("a", playerVideoId = "a", playerIdle = false, position = 1_800_000L)).isEqualTo(1_800_000L)
    }

    @Test
    fun `with nothing from the player the save falls back to what the screen last had`() {
        val fromPlayer = playerPositionFor("a", playerVideoId = null, playerIdle = true, position = 0L)

        assertThat(watchProgressPosition(screenStarted = false, isLive = false, screenPosition = 40_000L, playerPosition = fromPlayer))
            .isEqualTo(40_000L)
    }
}

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class WatchProgressSaveEffectTest {
    @get:Rule
    val rule = createComposeRule()

    private val video = fakeVideo()

    private fun show(
        viewModel: VideoPlayerViewModel,
        uiState: VideoPlayerUiState = fakeUiState(video = video),
        isPlaying: () -> Boolean = { true },
        screenPosition: () -> Long = { SCREEN_MS },
        started: (() -> Boolean)? = null,
        playerPosition: (() -> Long?)? = null,
    ) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            if (started == null || playerPosition == null) {
                WatchProgressSaveEffect(
                    video = video,
                    isPlaying = isPlaying(),
                    currentPosition = screenPosition,
                    duration = { DURATION_MS },
                    uiState = uiState,
                    viewModel = viewModel,
                )
            } else {
                WatchProgressSaveEffect(
                    video = video,
                    isPlaying = isPlaying(),
                    currentPosition = screenPosition,
                    duration = { DURATION_MS },
                    uiState = uiState,
                    viewModel = viewModel,
                    isScreenStarted = started,
                    playerPosition = playerPosition,
                )
            }
        }
        rule.waitForIdle()
    }

    private fun pass(ms: Long) {
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /** The test clock is driven by hand, so a state change needs a frame before its effect has restarted. */
    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeByFrame()
        rule.waitForIdle()
    }

    private fun VideoPlayerViewModel.savedAt(
        position: Long,
        times: Int,
    ) = verify(exactly = times) {
        savePlaybackPosition(
            videoId = video.id,
            position = position,
            duration = DURATION_MS,
            title = any(),
            thumbnailUrl = any(),
            channelName = any(),
            channelId = any(),
            isShort = any(),
        )
    }

    @Test
    fun `a screen that reads the player itself saves what it reports, as before`() {
        val viewModel = relaxedVideoPlayerViewModel()
        show(viewModel)

        pass(3_100L)
        viewModel.savedAt(SCREEN_MS, times = 1)

        pass(7_000L)
        viewModel.savedAt(SCREEN_MS, times = 2)
    }

    @Test
    fun `in the foreground the screen's position is saved even with a player to ask`() {
        val viewModel = relaxedVideoPlayerViewModel()
        show(viewModel, started = { true }, playerPosition = { PLAYER_MS })

        pass(10_100L)

        viewModel.savedAt(SCREEN_MS, times = 2)
        viewModel.savedAt(PLAYER_MS, times = 0)
    }

    @Test
    fun `in the background each save writes where the player is, not where the screen stopped`() {
        val viewModel = relaxedVideoPlayerViewModel()
        var playerMs = PLAYER_MS
        show(viewModel, started = { false }, playerPosition = { playerMs })

        pass(10_100L)
        viewModel.savedAt(PLAYER_MS, times = 2)

        playerMs = PLAYER_MS + 10_000L
        pass(10_000L)

        viewModel.savedAt(PLAYER_MS + 10_000L, times = 1)
        viewModel.savedAt(SCREEN_MS, times = 0)
    }

    @Test
    fun `a player stopped in the background leaves the saved position alone`() {
        val viewModel = relaxedVideoPlayerViewModel()
        var fromPlayer: Long? = PLAYER_MS
        show(viewModel, started = { false }, playerPosition = { fromPlayer })
        pass(10_100L)

        fromPlayer = null
        pass(30_000L)

        viewModel.savedAt(0L, times = 0)
        viewModel.savedAt(PLAYER_MS, times = 2)
        viewModel.savedAt(SCREEN_MS, times = 3)
    }

    @Test
    fun `coming back to the foreground goes back to the screen's position`() {
        val viewModel = relaxedVideoPlayerViewModel()
        var started = false
        show(viewModel, started = { started }, playerPosition = { PLAYER_MS })
        pass(10_100L)

        started = true
        pass(10_000L)
        viewModel.savedAt(PLAYER_MS, times = 2)

        viewModel.savedAt(SCREEN_MS, times = 1)
    }

    @Test
    fun `a paused video is saved once and then left alone`() {
        val viewModel = relaxedVideoPlayerViewModel()
        show(viewModel, isPlaying = { false }, started = { false }, playerPosition = { PLAYER_MS })

        pass(120_000L)

        viewModel.savedAt(PLAYER_MS, times = 1)
    }

    @Test
    fun `pausing ends the ten second saves and playing starts them again`() {
        val viewModel = relaxedVideoPlayerViewModel()
        var playing by mutableStateOf(true)
        show(viewModel, isPlaying = { playing })
        pass(10_100L)
        viewModel.savedAt(SCREEN_MS, times = 2)

        playing = false
        settle()
        pass(60_000L)
        viewModel.savedAt(SCREEN_MS, times = 2)

        playing = true
        settle()
        pass(10_100L)

        viewModel.savedAt(SCREEN_MS, times = 3)
    }

    @Test
    fun `a live stream in the background is tracked at the screen's measure and writes no history`() {
        val viewModel = relaxedVideoPlayerViewModel()
        show(viewModel, uiState = fakeUiState(video = video).copy(isLive = true), started = { false }, playerPosition = { PLAYER_MS })

        pass(10_100L)

        verify(exactly = 2) { viewModel.trackLivePlayback(video, SCREEN_MS) }
        viewModel.savedAt(SCREEN_MS, times = 0)
        viewModel.savedAt(PLAYER_MS, times = 0)
    }

    private companion object {
        const val SCREEN_MS = 40_000L
        const val PLAYER_MS = 900_000L
        const val DURATION_MS = 1_800_000L
    }
}
