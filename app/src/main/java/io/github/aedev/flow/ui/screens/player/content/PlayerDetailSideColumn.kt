package io.github.aedev.flow.ui.screens.player.content

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.data.local.PlayerRelatedCardStyle
import io.github.aedev.flow.data.model.RelatedCollection
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.player.EnhancedPlayerState
import io.github.aedev.flow.ui.components.videoplayer.sheet.LiveChatPreview
import io.github.aedev.flow.ui.screens.player.VideoPlayerViewModel
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerChaptersSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerCommentsPanelHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerDescriptionSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerDownloadSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerLiveChatColumn
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerQueueSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerSettingsSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerSleepTimerSheetHost
import io.github.aedev.flow.ui.screens.player.dialogs.PlayerTranscriptSheetHost
import io.github.aedev.flow.ui.screens.player.state.BindRelatedFocus
import io.github.aedev.flow.ui.screens.player.state.PlayerScreenState
import io.github.aedev.flow.ui.screens.player.state.PlayerSheet
import io.github.aedev.flow.ui.screens.player.state.RestingPaneContent
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerPreferencesState
import io.github.aedev.flow.ui.screens.player.state.VideoPlayerUiState
import io.github.aedev.flow.ui.screens.player.state.hasTranscriptTrack
import io.github.aedev.flow.ui.screens.player.state.rememberPlayerCommentsUiState
import io.github.aedev.flow.ui.screens.player.state.restingSidePane
import kotlinx.coroutines.launch

private val QueueCardHorizontalPadding = 12.dp
private val QueueCardVerticalPadding = 8.dp

/**
 * Supporting pane of the wide player layout. Comments, live chat, the description, the transcript,
 * the chapters, the queue, the download sheet, the settings sheet with every page it owns and the
 * sleep timer take the pane over when opened, so the video stays visible instead of being covered by
 * a bottom sheet (#918); otherwise it shows what [restingSidePane] picks.
 */
@Composable
internal fun PlayerDetailSideColumn(
    video: Video,
    uiState: VideoPlayerUiState,
    playerState: EnhancedPlayerState,
    viewModel: VideoPlayerViewModel,
    screenState: PlayerScreenState,
    prefs: VideoPlayerPreferencesState,
    commentsEnabled: Boolean,
    showRelatedVideos: Boolean,
    relatedCardStyle: PlayerRelatedCardStyle,
    relatedCollections: List<RelatedCollection>,
    onVideoClick: (Video) -> Unit,
    onPlaylistClick: (String) -> Unit,
    onChannelClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    canSaveComments: Boolean = true,
    queueCard: (@Composable () -> Unit)? = null,
) {
    val commentsUiState = rememberPlayerCommentsUiState(viewModel)
    val showsRelatedSkeleton = rememberRelatedSkeleton(video, uiState, screenState)
    val scope = rememberCoroutineScope()
    val playerPreferences = prefs.preferences
    val closeSheet = { screenState.closeSheet() }
    val closeLiveChat = {
        screenState.showLiveChatPanel = false
        screenState.closeSheet()
    }
    val resting =
        restingSidePane(
            liveChatAvailable = uiState.isLiveChatAvailable,
            liveChatOpen = screenState.showLiveChatPanel,
            showRelatedVideos = showRelatedVideos,
            commentsEnabled = commentsEnabled,
            commentsKeptOpen = prefs.sidePaneComments,
            isLive = uiState.isLive,
        )
    val closeComments: () -> Unit = { scope.launch { playerPreferences.setSidePaneComments(false) } }
    // Closing the comments the Comments card opened would land on the same comments at rest.
    val closeCommentsSheet = {
        screenState.closeSheet()
        if (resting.content == RestingPaneContent.COMMENTS) closeComments()
    }

    BoxWithConstraints(modifier) {
        val paneHeight = maxHeight
        val paneModifier = Modifier.fillMaxSize()
        when {
            screenState.activeSheet == PlayerSheet.Comments() && commentsEnabled -> {
                BackHandler(onBack = closeCommentsSheet)
                PaneContentColor {
                    PlayerCommentsPanelHost(
                        video = video,
                        screenState = screenState,
                        viewModel = viewModel,
                        commentsUiState = commentsUiState,
                        onNavigateToChannel = onChannelClick,
                        onClose = closeCommentsSheet,
                        modifier = paneModifier,
                        canSaveComments = canSaveComments,
                    )
                }
            }

            screenState.activeSheet == PlayerSheet.LiveChat() && uiState.isLiveChatAvailable -> {
                BackHandler(onBack = closeLiveChat)
                PaneContentColor {
                    PlayerLiveChatColumn(
                        messages = uiState.liveChatMessages,
                        isLoading = uiState.isLiveChatLoading,
                        onClose = closeLiveChat,
                        modifier = paneModifier,
                        isReplay = !uiState.isLive,
                        videoId = video.id,
                    )
                }
            }

            screenState.isSettingsOpen -> {
                BackHandler(onBack = closeSheet)
                PlayerSettingsSheetHost(
                    screenState = screenState,
                    playerState = playerState,
                    uiState = uiState,
                    viewModel = viewModel,
                    playerPreferences = playerPreferences,
                    videoDelayMs = prefs.videoDelay.menuDelayMs,
                    scope = scope,
                    rememberPlaybackSpeed = prefs.rememberPlaybackSpeed,
                    ambientModeEnabled = prefs.ambientModeEnabled,
                    ambientGlowEnabled = prefs.ambientGlowEnabled,
                    groupedQualitySelectorEnabled = prefs.groupedQualitySelectorEnabled,
                    rememberSubtitleLanguage = { language ->
                        scope.launch { playerPreferences.setPreferredSubtitleLanguage(language) }
                    },
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Description -> {
                BackHandler(onBack = closeSheet)
                PlayerDescriptionSheetHost(
                    video = video,
                    uiState = uiState,
                    viewModel = viewModel,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                    hasTranscriptTrack = hasTranscriptTrack(playerState),
                    onChaptersClick = { screenState.open(PlayerSheet.Chapters) },
                    onTranscriptClick = { screenState.open(PlayerSheet.Transcript) },
                    onChannelClick = onChannelClick,
                )
            }

            screenState.activeSheet == PlayerSheet.Transcript -> {
                BackHandler(onBack = closeSheet)
                PlayerTranscriptSheetHost(
                    viewModel = viewModel,
                    screenState = screenState,
                    playerState = playerState,
                    prefs = prefs,
                    chapters = uiState.chapters,
                    artworkUrl = video.thumbnailUrl,
                    exportTitle = video.title,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Chapters -> {
                BackHandler(onBack = closeSheet)
                PlayerChaptersSheetHost(
                    screenState = screenState,
                    chapters = uiState.chapters,
                    thumbnailUrl = video.thumbnailUrl,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Queue -> {
                BackHandler(onBack = closeSheet)
                PlayerQueueSheetHost(
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.Download -> {
                BackHandler(onBack = closeSheet)
                PlayerDownloadSheetHost(
                    video = video,
                    uiState = uiState,
                    playerState = playerState,
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            screenState.activeSheet == PlayerSheet.SleepTimer -> {
                BackHandler(onBack = closeSheet)
                PlayerSleepTimerSheetHost(
                    asSidePanel = true,
                    expandedHeight = paneHeight,
                    onDismiss = closeSheet,
                )
            }

            else -> {
                Column(paneModifier) {
                    if (queueCard != null) {
                        Box(Modifier.padding(horizontal = QueueCardHorizontalPadding, vertical = QueueCardVerticalPadding)) {
                            queueCard()
                        }
                    }
                    if (resting.liveChatEntry) {
                        LiveChatPreview(onClick = { screenState.showLiveChatPanel = true }, isReplay = !uiState.isLive)
                    }
                    BoxWithConstraints(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        val restingHeight = maxHeight
                        when (resting.content) {
                            RestingPaneContent.LIVE_CHAT -> {
                                PaneContentColor {
                                    PlayerLiveChatColumn(
                                        messages = uiState.liveChatMessages,
                                        isLoading = uiState.isLiveChatLoading,
                                        onClose = { screenState.showLiveChatPanel = false },
                                        modifier = paneModifier,
                                        isReplay = !uiState.isLive,
                                        videoId = video.id,
                                    )
                                }
                            }

                            RestingPaneContent.COMMENTS -> {
                                PaneContentColor {
                                    PlayerCommentsPanelHost(
                                        video = video,
                                        screenState = screenState,
                                        viewModel = viewModel,
                                        commentsUiState = commentsUiState,
                                        onNavigateToChannel = onChannelClick,
                                        onClose = closeComments,
                                        modifier = paneModifier,
                                        canSaveComments = canSaveComments,
                                    )
                                }
                            }

                            RestingPaneContent.DESCRIPTION -> {
                                PlayerDescriptionSheetHost(
                                    video = video,
                                    uiState = uiState,
                                    viewModel = viewModel,
                                    asSidePanel = true,
                                    expandedHeight = restingHeight,
                                    onDismiss = closeSheet,
                                    hasTranscriptTrack = hasTranscriptTrack(playerState),
                                    onChaptersClick = { screenState.open(PlayerSheet.Chapters) },
                                    onTranscriptClick = { screenState.open(PlayerSheet.Transcript) },
                                    onChannelClick = onChannelClick,
                                    showClose = false,
                                )
                            }

                            RestingPaneContent.RELATED -> {
                                val relatedListState = rememberLazyListState()
                                BindRelatedFocus(
                                    focus = screenState.relatedFocus,
                                    listState = relatedListState,
                                    firstIndex = if (uiState.isLiveChatAvailable) 1 else 0,
                                    enabled = !showsRelatedSkeleton && uiState.relatedVideos.isNotEmpty(),
                                )
                                LazyColumn(
                                    modifier = paneModifier,
                                    state = relatedListState,
                                    contentPadding = PaddingValues(bottom = 80.dp),
                                ) {
                                    if (uiState.isLiveChatAvailable) {
                                        item {
                                            LiveChatPreview(onClick = { screenState.showLiveChatPanel = true }, isReplay = !uiState.isLive)
                                        }
                                    }
                                    if (showsRelatedSkeleton) {
                                        relatedVideosSkeleton(video.thumbnailUrl, relatedCardStyle)
                                    } else {
                                        relatedVideosContent(
                                            relatedVideos = uiState.relatedVideos,
                                            onVideoClick = onVideoClick,
                                            cardStyle = relatedCardStyle,
                                            firstCardModifier = Modifier.focusRequester(screenState.relatedFocus.firstCard),
                                            upNextVideoId = uiState.labelledUpNext(playerState.hasNext),
                                            collections = relatedCollections,
                                            onPlaylistClick = onPlaylistClick,
                                        )
                                        if (uiState.relatedVideos.isNotEmpty()) {
                                            relatedVideosFooter(
                                                continuation = uiState.relatedContinuation,
                                                append = uiState.relatedAppend,
                                                enabled = screenState.isPlayerExpanded,
                                                onLoadMore = { viewModel.loadMoreRelated(video.id) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The pane draws on the page background, not a Surface, so untinted panel icons need a content colour. */
@Composable
private fun PaneContentColor(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
}
