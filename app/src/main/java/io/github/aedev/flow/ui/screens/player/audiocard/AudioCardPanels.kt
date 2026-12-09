package io.github.aedev.flow.ui.screens.player.audiocard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.ui.components.videoplayer.settings.PlayerSettingsSpeedPage
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerChaptersSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerCommentsPanelHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerDescriptionSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerQueueSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerSleepTimerSheetHost
import io.github.aedev.flow.ui.screens.player.saveChosenPlaybackSpeed
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.github.aedev.flow.ui.screens.player.state.rememberPlayerCommentsUiState

private val SpeedPanelPadding = 16.dp

/** A panel of the control card. Each is one of the player's own sheets, hosted the way the fullscreen side panel hosts it. */
internal enum class AudioCardPanel(
    val label: Int,
) {
    Chapters(R.string.chapters),
    Speed(R.string.audio_card_speed),
    Queue(R.string.audio_card_queue),
    Comments(R.string.comments),
    Info(R.string.audio_card_info),
    Sleep(R.string.audio_card_sleep),
}

@Composable
internal fun AudioCardPanelContent(
    panel: AudioCardPanel,
    video: Video,
    uiState: VideoPlayerUiState,
    viewModel: VideoPlayerViewModel,
    screenState: PlayerScreenState,
    panelHeight: Dp,
    currentSpeed: Float,
    onOpenPanel: (AudioCardPanel) -> Unit,
    onNavigateToChannel: (String) -> Unit,
    onClose: () -> Unit,
) {
    when (panel) {
        AudioCardPanel.Chapters -> {
            PlayerChaptersSheetHost(
                screenState = screenState,
                chapters = uiState.chapters,
                thumbnailUrl = video.thumbnailUrl,
                asSidePanel = true,
                expandedHeight = panelHeight,
                onDismiss = onClose,
            )
        }

        AudioCardPanel.Speed -> {
            AudioCardSpeedPanel(video = video, currentSpeed = currentSpeed, onClose = onClose)
        }

        AudioCardPanel.Queue -> {
            PlayerQueueSheetHost(asSidePanel = true, expandedHeight = panelHeight, onDismiss = onClose)
        }

        AudioCardPanel.Comments -> {
            PlayerCommentsPanelHost(
                videoId = video.id,
                screenState = screenState,
                viewModel = viewModel,
                commentsUiState = rememberPlayerCommentsUiState(viewModel),
                artworkUrl = video.thumbnailUrl,
                onNavigateToChannel = onNavigateToChannel,
                onClose = onClose,
                modifier = Modifier.fillMaxSize(),
                canFollowVideo = false,
            )
        }

        AudioCardPanel.Info -> {
            PlayerDescriptionSheetHost(
                video = video,
                uiState = uiState,
                viewModel = viewModel,
                asSidePanel = true,
                expandedHeight = panelHeight,
                onDismiss = onClose,
                onChaptersClick = { onOpenPanel(AudioCardPanel.Chapters) }.takeIf { uiState.chapters.isNotEmpty() },
                onChannelClick = onNavigateToChannel,
            )
        }

        AudioCardPanel.Sleep -> {
            PlayerSleepTimerSheetHost(asSidePanel = true, expandedHeight = panelHeight, onDismiss = onClose)
        }
    }
}

/** The settings sheet's speed page, saving the choice the way the player does. */
@Composable
private fun AudioCardSpeedPanel(
    video: Video,
    currentSpeed: Float,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val preferences = remember(context) { PlayerPreferences(context) }
    val rememberPlaybackSpeed by preferences.rememberPlaybackSpeed.collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(SpeedPanelPadding)) {
        PlayerSettingsSpeedPage(
            currentSpeed = currentSpeed,
            onSpeedSelected = { speed ->
                EnhancedPlayerManager.getInstance().setPlaybackSpeed(speed)
                scope.saveChosenPlaybackSpeed(
                    playerPreferences = preferences,
                    speed = speed,
                    rememberPlaybackSpeed = rememberPlaybackSpeed,
                    channelId = video.channelId,
                )
            },
            onSpeedSelectionFinished = onClose,
        )
    }
}
