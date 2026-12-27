package io.github.aedev.flow.ui.screens.player.audiocard

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.ui.components.shared.FlowBottomSheet
import io.github.aedev.flow.ui.components.shared.FlowFilterChip
import io.github.aedev.flow.ui.components.shared.MediaThumbnail
import io.github.aedev.flow.ui.components.shared.defaultSheetExpandedHeight
import io.github.aedev.flow.ui.components.shared.rememberFlowBottomSheetState
import io.github.aedev.flow.ui.components.videoplayer.VideoBarSwipeActions
import io.github.aedev.flow.ui.components.videoplayer.rememberPolledPlayback
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.state.CommentsPlace
import io.github.aedev.flow.ui.screens.player.state.hasVisibleQueue
import io.github.aedev.flow.ui.screens.player.state.rememberPlayerScreenState

private val CardPadding = 16.dp
private val ThumbnailWidth = 96.dp
private val SectionSpacing = 12.dp
private val ChipSpacing = 8.dp

/** Leaves the card short of the window, so the sheet never re-anchors under the status bar. */
private const val PANEL_HEIGHT_FRACTION = 0.6f

/**
 * What the audio bar opens when Settings › Tapping the audio bar is set to the control card (#2289):
 * the transport, and the player's chapters, speed, queue, comments, info and sleep timer as panels
 * inside the card, with video still off. A swipe up on the bar still opens the full player.
 */
@Composable
internal fun AudioControlCard(
    viewModel: VideoPlayerViewModel,
    actions: VideoBarSwipeActions,
    commentsPlace: CommentsPlace,
    onOpenPlayer: () -> Unit,
    onNavigateToChannel: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val manager = EnhancedPlayerManager.getInstance()
    val playerState by manager.playerState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val video: Video = uiState.cachedVideo ?: return
    val playback by rememberPolledPlayback(playerState.playWhenReady)
    // The panels read the playhead from a screen state; the card's own one follows the 1 Hz poll.
    val screenState = rememberPlayerScreenState(commentsPlace)
    LaunchedEffect(playback) {
        screenState.currentPosition = playback.positionMs
        screenState.duration = playback.durationMs
    }
    val sheetState = rememberFlowBottomSheetState()
    var panel by rememberSaveable { mutableStateOf<AudioCardPanel?>(null) }
    val panels =
        AudioCardPanel.entries.filter {
            when (it) {
                AudioCardPanel.Chapters -> uiState.chapters.isNotEmpty()
                AudioCardPanel.Queue -> hasVisibleQueue(playerState.queueTitle, playerState.queueSize)
                AudioCardPanel.Comments -> !LocalMediaIds.isLocal(video.id)
                else -> true
            }
        }
    LaunchedEffect(panel, video.id) {
        if (panel == AudioCardPanel.Comments) viewModel.ensureCommentsLoaded(video.id)
    }
    val panelHeight = defaultSheetExpandedHeight() * PANEL_HEIGHT_FRACTION
    val leaveFor: (String) -> Unit = { ref -> sheetState.dismiss { onNavigateToChannel(ref) } }

    FlowBottomSheet(onDismiss = onDismiss, state = sheetState) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = CardPadding)
                    .padding(bottom = CardPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            AudioCardHeader(video = video, onOpenPlayer = { sheetState.dismiss(onOpenPlayer) })
            AudioCardTransport(
                playback = { playback },
                isPlaying = playerState.playWhenReady,
                isBuffering = playerState.isBuffering,
                actions = actions,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(ChipSpacing),
            ) {
                panels.forEach { option ->
                    FlowFilterChip(
                        label = stringResource(option.label),
                        selected = panel == option,
                        onClick = { panel = if (panel == option) null else option },
                    )
                }
            }
            val open = panel?.takeIf { it in panels }
            if (open != null) {
                Box(modifier = Modifier.fillMaxWidth().height(panelHeight)) {
                    AudioCardPanelContent(
                        panel = open,
                        video = video,
                        uiState = uiState,
                        viewModel = viewModel,
                        screenState = screenState,
                        panelHeight = panelHeight,
                        currentSpeed = playerState.playbackSpeed,
                        onOpenPanel = { panel = it },
                        onNavigateToChannel = leaveFor,
                        onClose = { panel = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioCardHeader(
    video: Video,
    onOpenPlayer: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SectionSpacing),
    ) {
        MediaThumbnail(
            videoId = video.id,
            thumbnailUrl = video.thumbnailUrl,
            width = ThumbnailWidth,
            shape = MaterialTheme.shapes.medium,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = video.channelName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onOpenPlayer) {
            Icon(Icons.Rounded.OpenInFull, contentDescription = stringResource(R.string.audio_card_open_player))
        }
    }
}
