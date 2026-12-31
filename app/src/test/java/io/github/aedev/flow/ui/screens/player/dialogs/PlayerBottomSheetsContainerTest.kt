package io.github.aedev.flow.ui.screens.player.dialogs

import android.app.Application
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.screens.player.VideoDelayUiState
import io.github.aedev.flow.ui.screens.player.fakePlayerState
import io.github.aedev.flow.ui.screens.player.fakeUiState
import io.github.aedev.flow.ui.screens.player.fakeVideo
import io.github.aedev.flow.ui.screens.player.relaxedVideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.state.PlayerCommentsUiState
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.PlayerSheet
import io.github.aedev.flow.ui.screens.player.state.rememberVideoPlayerPreferences
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Pins when [PlayerBottomSheetsContainer] mounts [PlayerSheet.LiveChat] in the bottom-sheet slot
 * versus deferring it to the wide supporting pane or fullscreen side panel.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp")
class PlayerBottomSheetsContainerTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun string(id: Int) = context.getString(id)

    private fun setContainer(
        screenState: PlayerScreenState,
        hostedInSidePanel: Boolean,
        isLiveChatAvailable: Boolean = true,
    ) {
        val video = fakeVideo()
        val uiState = fakeUiState(video = video, isLiveChatAvailable = isLiveChatAvailable)
        rule.setContent {
            MaterialTheme {
                PlayerBottomSheetsContainer(
                    onLoadReplies = {},
                    onLoadMoreReplies = {},
                    screenState = screenState,
                    uiState = uiState,
                    video = video,
                    completeVideo = video,
                    disableShortsPlayer = false,
                    showShortsPlayerPrompt = false,
                    viewModel = relaxedVideoPlayerViewModel(),
                    playerState = fakePlayerState(),
                    prefs = rememberVideoPlayerPreferences(LocalContext.current, VideoDelayUiState()),
                    commentsUiState = PlayerCommentsUiState(),
                    onPlayAsShort = {},
                    hostedInSidePanel = hostedInSidePanel,
                )
            }
        }
        rule.waitForIdle()
    }

    @Test
    fun liveChatBottomSheetDoesNotRenderWhenHostedInSidePanel() {
        setContainer(
            screenState = PlayerScreenState().apply { open(PlayerSheet.LiveChat()) },
            hostedInSidePanel = true,
        )

        rule.onNodeWithText(string(R.string.chat_replay)).assertDoesNotExist()
        rule.onRoot().onChildren().assertCountEquals(0)
    }

    @Test
    fun liveChatBottomSheetRendersWhenNotHostedInSidePanel() {
        setContainer(
            screenState = PlayerScreenState().apply { open(PlayerSheet.LiveChat()) },
            hostedInSidePanel = false,
        )

        rule.onNodeWithText(string(R.string.chat_replay)).assertExists()
    }
}
