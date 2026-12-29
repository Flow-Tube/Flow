package io.github.aedev.flow.ui.screens.player

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.data.account.AccountActions
import io.github.aedev.flow.data.account.AccountWatch
import io.github.aedev.flow.data.engagement.FeedInvalidationBus
import io.github.aedev.flow.data.engagement.FeedbackUndo
import io.github.aedev.flow.data.engagement.HiddenPositions
import io.github.aedev.flow.data.engagement.VideoEngagementUseCase
import io.github.aedev.flow.data.engagement.VideoFeedbackUseCase
import io.github.aedev.flow.data.local.*
import io.github.aedev.flow.data.localmedia.LocalMediaDetails
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.profile.BeforeProfileSwitch
import io.github.aedev.flow.data.repository.PlaylistQueueSources
import io.github.aedev.flow.data.repository.SponsorBlockRepository
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.transcript.TranscriptRepository
import io.github.aedev.flow.data.video.AutoDownloadTrigger
import io.github.aedev.flow.data.video.RecentVideoQueues
import io.github.aedev.flow.data.video.SavedVideoQueue
import io.github.aedev.flow.data.video.VideoDownloadManager
import io.github.aedev.flow.data.video.VideoQueueStore
import io.github.aedev.flow.di.IoDispatcher
import io.github.aedev.flow.di.NetworkIoDispatcher
import io.github.aedev.flow.innertube.pages.VideoCommentSort
import io.github.aedev.flow.innertube.pages.VideoDescriptionPage
import io.github.aedev.flow.player.EnhancedPlayerManager
import io.github.aedev.flow.player.GlobalPlayerState
import io.github.aedev.flow.player.LifecyclePlaybackPreferences
import io.github.aedev.flow.player.external.ExternalPlayerHandoff
import io.github.aedev.flow.player.queue.QueuePageSource
import io.github.aedev.flow.player.stream.PlaybackLoadResolver
import io.github.aedev.flow.player.stream.ResetYouTubeSession
import io.github.aedev.flow.player.stream.UpcomingPoll
import io.github.aedev.flow.player.stream.UpcomingPremiereProbe
import io.github.aedev.flow.ui.components.videoplayer.info.WatchAction
import io.github.aedev.flow.ui.components.videoplayer.info.WatchActionOrder
import io.github.aedev.flow.ui.screens.player.state.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

private const val QUEUE_SAVE_DEBOUNCE_MS = 1_000L

/**
 * Owns the player screen's state and every session entry point the UI calls: what plays, what the
 * player reports back, and what the surrounding controllers are armed with.
 *
 * The state has two writers by responsibility: [PlaybackRequestController] writes what an entry
 * point and the player's own state changes land on, [PlaybackSessionApplier] writes what a resolved
 * load lands on. Both hold the one flow constructed here and gate on the same load token.
 */
@OptIn(FlowPreview::class)
@HiltViewModel
class VideoPlayerViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: YouTubeRepository,
        private val transcriptRepository: TranscriptRepository,
        private val viewHistory: ViewHistory,
        private val engagement: VideoEngagementUseCase,
        private val playlistRepository: io.github.aedev.flow.data.local.PlaylistRepository,
        private val playerPreferences: PlayerPreferences,
        private val videoDownloadManager: VideoDownloadManager,
        private val videoQueueStore: VideoQueueStore,
        private val recentQueues: RecentVideoQueues,
        private val queueSources: PlaylistQueueSources,
        private val watchLaterCleanup: WatchLaterCleanup,
        private val offlineSubtitleStore: io.github.aedev.flow.data.video.OfflineSubtitleStore,
        private val localSubtitles: io.github.aedev.flow.data.localmedia.LocalSubtitles,
        private val sponsorBlockRepository: SponsorBlockRepository,
        private val liveChatRepository: io.github.aedev.flow.data.repository.LiveChatRepository,
        private val homeFeedCacheRepository: HomeFeedCacheRepository,
        private val playerManager: EnhancedPlayerManager,
        private val upcomingPremiereProbe: UpcomingPremiereProbe,
        private val playbackResolver: PlaybackLoadResolver,
        notesRepository: io.github.aedev.flow.data.notes.NotesRepository,
        private val videoStats: io.github.aedev.flow.data.stats.VideoStatsRecorder,
        private val localMediaDetails: LocalMediaDetails,
        private val lifecyclePlayback: LifecyclePlaybackPreferences,
        private val autoDownload: AutoDownloadTrigger,
        private val resetYouTubeSession: ResetYouTubeSession,
        private val feedback: VideoFeedbackUseCase,
        private val externalPlayer: ExternalPlayerHandoff,
        @NetworkIoDispatcher private val networkDispatcher: CoroutineDispatcher,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
        accountActions: Optional<AccountActions> = Optional.empty(),
        accountWatch: Optional<AccountWatch> = Optional.empty(),
    ) : ViewModel() {
        internal val accountReports = PlayerAccountReports(accountActions.orElse(null), playerManager, viewModelScope)

        private val _uiState = MutableStateFlow(VideoPlayerUiState())
        val uiState: StateFlow<VideoPlayerUiState> = _uiState.asStateFlow()

        private val notes = PlayerNotes(notesRepository, playerPreferences, viewModelScope)

        val videoNote: StateFlow<String?> = notes.note
        val videoNotesEnabled: StateFlow<Boolean> = notes.enabled

        val aiReportEnabled: StateFlow<Boolean> =
            playerPreferences.aiListReportEnabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

        fun saveVideoNote(
            videoId: String,
            text: String,
        ) = notes.save(videoId, text, _uiState.value.cachedVideo)

        private val collaborators: PlayerCollaborators =
            PlayerCollaborators(
                context = context,
                repository = repository,
                transcriptRepository = transcriptRepository,
                viewHistory = viewHistory,
                engagement = engagement,
                playerPreferences = playerPreferences,
                videoDownloadManager = videoDownloadManager,
                offlineSubtitleStore = offlineSubtitleStore,
                localSubtitles = localSubtitles,
                sponsorBlockRepository = sponsorBlockRepository,
                liveChatRepository = liveChatRepository,
                homeFeedCacheRepository = homeFeedCacheRepository,
                playerManager = playerManager,
                upcomingPremiereProbe = upcomingPremiereProbe,
                videoStats = videoStats,
                uiState = _uiState,
                scope = viewModelScope,
                networkDispatcher = networkDispatcher,
                ioDispatcher = ioDispatcher,
                playbackResolver = playbackResolver,
                localMediaDetails = localMediaDetails,
                notes = notes,
                autoDownload = autoDownload,
                resumePlayback = ::playVideo,
                savedQueue = videoQueueStore::load,
                resumeQueue = ::playSavedQueue,
                accountWatch = accountWatch.orElse(null),
                accountActions = accountActions.orElse(null),
            )

        private val comments = collaborators.comments
        private val descriptions = collaborators.descriptions
        private val liveCounts = collaborators.liveCounts
        private val transcripts = collaborators.transcripts
        private val watchSessions = collaborators.watchSessions
        private val liveChat = collaborators.liveChat
        private val engagementState = collaborators.engagementState
        private val upcomingPremiere = collaborators.upcomingPremiere
        private val sessionApplier = collaborators.sessionApplier
        private val recovery = collaborators.recovery
        private val settings = collaborators.settings
        private val presence = collaborators.presence
        private val loads = collaborators.loads

        val commentsState: StateFlow<List<Comment>> = comments.comments
        val isLoadingComments: StateFlow<Boolean> = comments.isLoading
        val hasMoreComments: StateFlow<Boolean> = comments.hasMore
        val isLoadingMoreComments: StateFlow<Boolean> = comments.isLoadingMore
        val commentSortOptions: StateFlow<List<VideoCommentSort>> = comments.sortOptions
        val commentTotalText: StateFlow<String?> = comments.totalText
        val commentsDisabled: StateFlow<Boolean> = comments.isDisabled

        val oldestCommentsCapped: StateFlow<Boolean> = comments.oldestCapped
        val descriptionState: StateFlow<VideoDescriptionPage?> = descriptions.description
        val transcriptState: StateFlow<TranscriptState> = transcripts.state

        val canGoPrevious: StateFlow<Boolean> = loads.canGoPrevious

        private val requests =
            PlaybackRequestController(
                context = context,
                uiState = _uiState,
                playerManager = playerManager,
                playerPreferences = playerPreferences,
                lifecyclePlayback = lifecyclePlayback,
                autoDownload = autoDownload,
                resetYouTubeSession = resetYouTubeSession,
                collaborators = collaborators,
                loads = loads,
                recovery = recovery,
                presence = presence,
                scope = viewModelScope,
            )

        val expandPlayerRequest: SharedFlow<Unit> = requests.expandPlayerRequest
        val fullscreenOpen: StateFlow<String?> = presence.fullscreenOpen

        fun consumeFullscreenOpen(videoId: String) = presence.consumeFullscreenOpen(videoId)

        /** Arms the live chat for [videoId]; the drip loop itself waits for a visible panel. */
        fun maybeStartLiveChat(videoId: String) = liveChat.start(videoId)

        fun stopLiveChat() = liveChat.stop()

        fun setLiveChatPanelVisible(visible: Boolean) = liveChat.setPanelVisible(visible)

        fun setAutoplayHold(hold: Boolean) = playerManager.setAutoplayHold(hold)

        fun setWritingHold(hold: Boolean) = playerManager.setWritingHold(hold)

        /** The next related page, asked for when the lane's end comes into view. */
        fun loadMoreRelated(videoId: String) = collaborators.relatedPages.loadMore(videoId)

        private val unregisterBeforeSwitch = BeforeProfileSwitch.register(watchSessions::finalizeActiveSession)

        override fun onCleared() {
            super.onCleared()
            unregisterBeforeSwitch()
            watchSessions.finalizeActiveSession()
            stopLiveChat()
        }

        val downloadedVideoIds =
            videoDownloadManager.downloadedVideos
                .map { list -> list.map { it.video.id }.toSet() }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

        val videoTitleMaxLines: StateFlow<Int> =
            playerPreferences.videoTitleMaxLines.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1)

        val hashtagsAboveTitle: StateFlow<Boolean> =
            playerPreferences.videoHashtagsAboveTitle.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

        val combineShareActions: StateFlow<Boolean> =
            playerPreferences.combineShareActions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

        val iconOnlyActions: StateFlow<Boolean> =
            playerPreferences.iconOnlyWatchActions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

        internal val watchActions: StateFlow<List<WatchAction>> =
            combine(
                playerPreferences.watchActionOrder,
                playerPreferences.hiddenWatchActions,
                playerPreferences.combineShareActions,
            ) { order, hidden, combineShare ->
                WatchActionOrder.withShare(WatchActionOrder.resolve(order, hidden), combineShare)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), WatchActionOrder.DEFAULT)

        fun isVideoSavedToAnyPlaylist(videoId: String): Flow<Boolean> = playlistRepository.isVideoSavedToAnyPlaylistFlow(videoId)

        init {
            loads.start()

            // The first value is the empty queue of a fresh process; saving it would erase the one to restore.
            // Closing the player empties the queue too, so only a video playing on its own drops the saved one.
            combine(
                playerManager.queueVideos,
                playerManager.currentQueueIndexState,
                GlobalPlayerState.currentVideo.map { it != null }.distinctUntilChanged(),
                ::Triple,
            ).drop(1)
                .debounce(QUEUE_SAVE_DEBOUNCE_MS)
                .filter { (videos, _, isVideoOpen) -> videos.isNotEmpty() || isVideoOpen }
                .onEach { (videos, index) ->
                    videoQueueStore.save(videos, index, playerManager.playerState.value.queueTitle, playerManager.queueSourceSpec)
                }.launchIn(viewModelScope)

            combine(
                playerManager.queueVideos,
                playerManager.currentQueueIndexState,
                GlobalPlayerState.currentVideo.distinctUntilChanged { old, new -> old?.id == new?.id },
                ::Triple,
            ).debounce(QUEUE_SAVE_DEBOUNCE_MS)
                .onEach { (videos, index, playing) ->
                    playing ?: return@onEach
                    recentQueues.onPlaying(
                        playing,
                        videos,
                        index,
                        playerManager.playerState.value.queueTitle,
                        playerManager.queueSourceSpec,
                    )
                }.launchIn(viewModelScope)

            playerPreferences.liveChatEnabled.onEach(liveChat::setEnabled).launchIn(viewModelScope)

            combine(liveChat.messages, liveChat.isLoading, liveChat.isAvailable, ::Triple)
                .onEach { (messages, isLoading, isAvailable) ->
                    _uiState.update { it.applyLiveChat(messages, isLoading, isAvailable) }
                }.launchIn(viewModelScope)

            recovery.collectPlayerEvents()

            // The player outlives this screen; a recreated one must not show video it holds back (#2785).
            playerManager.soundOnlyHeld
                .onEach { held -> _uiState.update { it.withSoundOnlyHeld(held) } }
                .launchIn(viewModelScope)

            playerManager.playerState
                .onEach(requests::onPlayerStateChanged)
                .launchIn(viewModelScope)

            accountReports.reportPauses()

            playerManager.playbackCompletedEvent
                .onEach { completion ->
                    watchSessions.markCompleted(completion)
                    watchLaterCleanup.onFinished(completion.videoId)
                }.launchIn(viewModelScope)

            presence.restoreLastWatchedSession()

            val hiddenRelated = HiddenPositions()
            FeedInvalidationBus.events
                .onEach { event ->
                    _uiState.update { it.applyFeedInvalidation(event, hiddenRelated) }
                    if (event is FeedInvalidationBus.Event.WatchedMark) onWatchedMark(event)
                }.launchIn(viewModelScope)

            settings.collectAutoplayPreference()
            upcomingPremiere.collectReminderState()
        }

        fun resumeRestoredSession(stayMini: Boolean = false) = presence.resumeRestoredSession(stayMini)

        fun dismissContinueWatching() = presence.dismissContinueWatching()

        fun ensureNotificationServiceRunning() = presence.ensureNotificationServiceRunning()

        fun clearResumedInMiniPlayer() = presence.clearResumedInMiniPlayer()

        fun toggleUpcomingReminder() = upcomingPremiere.toggleReminder()

        fun syncWithCurrentPlayerVideo(video: Video) = loads.syncWith(video)

        /**
         * Plays a video by immediately caching metadata and triggering stream load.
         * This ensures the UI shows video info immediately while streams are fetched.
         * [userOpened] is false when the video only follows another (next, previous), which keeps playing.
         * [startPositionMs] opens it at that time instead of where the viewer left it.
         */
        fun playVideo(
            video: Video,
            userOpened: Boolean = true,
            startPositionMs: Long? = null,
        ) = requests.playVideo(video, userOpened, startPositionMs)

        /** Opens [video] from History, inside the playlist it was last played from when there was one. */
        fun playFromHistory(video: Video) {
            viewModelScope.launch {
                val queue = if (GlobalPlayerState.currentVideo.value?.id == video.id) null else recentQueues.find(video.id)
                if (queue != null) playSavedQueue(queue) else playVideo(video)
            }
        }

        private fun playSavedQueue(saved: SavedVideoQueue) =
            playPlaylist(saved.videos, saved.index, saved.title, more = saved.source?.let(queueSources::from))

        fun playLocalVideo(
            video: Video,
            contentUri: String,
        ) = requests.playLocalVideo(video, contentUri)

        fun clearVideo() = requests.clearVideo()

        fun startBackgroundPlayback(explicit: Boolean = true) = presence.startBackgroundPlayback(explicit)

        fun resetDismissState() = presence.resetDismissState()

        fun showVideoPlayer() = presence.showVideoPlayer()

        fun playSoundOnlyHere() = presence.playSoundOnlyHere()

        /** Opens the full player over the audio bar and leaves playback sound only. */
        fun openSoundOnly() = requests.expandPlayer()

        fun resetSessionAndRetry() = requests.resetSessionAndRetry()

        fun retryLoadVideo(reuseLoadedStreams: Boolean = true) = requests.retryLoadVideo(reuseLoadedStreams)

        /** Pauses here and plays the open video in another app on this phone, or says why it can't. */
        fun openInExternalPlayer(
            videoId: String,
            title: String,
            isShort: Boolean,
            isLive: Boolean,
        ) = externalPlayer.open(videoId, title, isShort, isLive)

        fun streamOnline() = requests.streamOnline()

        fun ensurePlaybackPrepared(videoId: String) = loads.ensurePrepared(videoId)

        /** [shuffle] turns the queue's shuffle on or off for this list; null keeps the current setting. */
        fun playPlaylist(
            videos: List<Video>,
            startIndex: Int,
            title: String? = null,
            shuffle: Boolean? = null,
            more: QueuePageSource? = null,
        ) = requests.playPlaylist(videos, startIndex, title, shuffle, more)

        fun playNext() = requests.playNext()

        fun playPrevious() = requests.playPrevious()

        /** Loads [videoId]'s streams; see [PlaybackLoadController.load]. */
        fun loadVideoInfo(
            videoId: String,
            isWifi: Boolean = true,
            forceRefresh: Boolean = false,
            escalateToSabr: Boolean = false,
            resumePositionOverrideMs: Long? = null,
        ) = loads.load(videoId, isWifi, forceRefresh, escalateToSabr, resumePositionOverrideMs)

        /** One light look at a video counting down; see [UpcomingPremiereProbe.poll]. */
        suspend fun pollUpcoming(videoId: String): UpcomingPoll? = upcomingPremiereProbe.poll(videoId)

        fun switchQuality(quality: VideoQuality) = settings.switchQuality(quality)

        fun savePlaybackPosition(
            videoId: String,
            position: Long,
            duration: Long,
            title: String,
            thumbnailUrl: String,
            channelName: String = "",
            channelId: String = "",
            isShort: Boolean = false,
        ) {
            val player = playerManager.playerState.value
            if (!positionBelongsTo(videoId, player.currentVideoId, playerLoaded = player.isPrepared)) return
            watchSessions.savePlaybackPosition(
                videoId = videoId,
                positionMs = position,
                durationMs = duration,
                title = title,
                thumbnailUrl = thumbnailUrl,
                channelName = channelName,
                channelId = channelId,
                isShort = isShort,
                isLocal = LocalMediaIds.isLocal(videoId),
            )
            accountReports.onProgress(videoId, position, duration, isShort)
            viewModelScope.launch { watchLaterCleanup.onProgress(videoId, position, duration) }
        }

        /** The app is going to the background: the recap gets the open session's progress so far. */
        fun checkpointWatchSession() = watchSessions.checkpoint()

        /**
         * Marks the playing [video] watched, or takes the mark back, while it plays on (#2632).
         * [onDone] gets the undo, or null when the change could not be saved.
         */
        fun setWatched(
            video: Video,
            watched: Boolean,
            onDone: (FeedbackUndo?) -> Unit,
        ) {
            viewModelScope.launch {
                if (watched) watchSessions.holdWatched(video.id) else watchSessions.releaseWatched(video.id)
                val undo =
                    try {
                        // A Short played here is not graded by its session, so its mark still teaches.
                        if (watched) feedback.markWatched(video, gradedAtEnd = !video.isShort) else feedback.markUnwatched(video)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (watched) watchSessions.releaseWatched(video.id)
                        null
                    }
                onDone(undo)
            }
        }

        /** A card can mark the video that plays here, in the mini player for one; its mark is held like the player's own. */
        private fun onWatchedMark(mark: FeedInvalidationBus.Event.WatchedMark) {
            if (!mark.marked) {
                watchSessions.releaseWatched(mark.videoId)
            } else if (GlobalPlayerState.currentVideo.value?.id == mark.videoId) {
                watchSessions.holdWatched(mark.videoId)
            }
        }

        fun undoWatched(
            undo: FeedbackUndo,
            wasMarked: Boolean,
        ) {
            viewModelScope.launch {
                if (wasMarked) watchSessions.releaseWatched(undo.video.id) else watchSessions.holdWatched(undo.video.id)
                feedback.undo(undo)
            }
        }

        /** Live streams keep no history row in Flow; their watching time goes to the recap. */
        fun trackLivePlayback(
            video: Video,
            position: Long,
        ) {
            watchSessions.trackLive(video, position)
            accountReports.onLive(video.id, position)
        }

        /** A SponsorBlock segment the player just skipped, for the recap's time-saved total. */
        fun onSponsorSegmentSkipped(
            category: String,
            skippedMs: Long,
        ) = videoStats.onSponsorSkip(category, skippedMs)

        fun reloadSponsorSegments(videoId: String) = playerManager.reloadSponsorSegments(videoId)

        fun toggleSubscription(
            channelId: String,
            channelName: String,
            channelThumbnail: String,
        ) = engagementState.toggleSubscription(channelId, channelName, channelThumbnail)

        fun setNotificationEnabled(
            channelId: String,
            enabled: Boolean,
        ) = engagementState.setNotificationEnabled(channelId, enabled)

        fun likeVideo(
            videoId: String,
            title: String,
            thumbnail: String,
            channelName: String,
            channelId: String = "",
        ) = engagementState.like(videoId, title, thumbnail, channelName, channelId)

        /** Likes [video] under [title], the one the screen shows, or clears a like already there. */
        fun toggleLike(
            video: Video,
            title: String,
        ) {
            if (_uiState.value.likeState == "LIKED") {
                engagementState.removeLike(video.id)
            } else {
                likeVideo(video.id, title, video.thumbnailUrl, video.channelName)
            }
        }

        fun toggleDislike(videoId: String) {
            if (_uiState.value.likeState == "DISLIKED") {
                engagementState.removeLike(videoId)
            } else {
                engagementState.dislike(videoId)
            }
        }

        fun loadSubscriptionAndLikeState(
            channelId: String,
            videoId: String,
        ) = engagementState.observe(channelId, videoId)

        fun toggleAutoplay(enabled: Boolean) = settings.toggleAutoplay(enabled)

        /** Adds a subtitle file to the device file or download that is playing; false when unreadable. */
        suspend fun addSubtitleFile(uri: android.net.Uri): Boolean = sessionApplier.subtitleFiles.add(uri)

        suspend fun subtitleFolder(): android.net.Uri? = sessionApplier.subtitleFiles.folder()

        /** Shifts the captions by [offsetMs]: positive shows them later. */
        fun setSubtitleOffset(offsetMs: Long) {
            viewModelScope.launch { sessionApplier.subtitleFiles.setOffset(offsetMs) }
        }

        fun toggleLoop(enabled: Boolean) = settings.toggleLoop(enabled)

        fun loadTranscript(trackUrl: String?) = transcripts.load(trackUrl)

        fun loadDescription(videoId: String) {
            if (LocalMediaIds.isLocal(videoId)) {
                descriptions.clear()
                return
            }
            descriptions.load(videoId)
        }

        /** Refreshes a live video's counts until cancelled; the watch page runs it only while on screen. */
        suspend fun refreshLiveCounts(videoId: String) = liveCounts.run(videoId)

        fun loadComments(videoId: String) {
            if (LocalMediaIds.isLocal(videoId)) {
                comments.clear()
                return
            }
            comments.load(videoId)
        }

        /** For a surface that shows comments outside the watch page, which loads its own. */
        fun ensureCommentsLoaded(videoId: String) {
            if (!LocalMediaIds.isLocal(videoId)) comments.ensureLoaded(videoId)
        }

        fun loadMoreComments(videoId: String) = comments.loadMore(videoId)

        fun selectCommentSort(
            videoId: String,
            sort: VideoCommentSort,
        ) = comments.selectSort(videoId, sort)

        fun selectOldestComments(
            videoId: String,
            newest: VideoCommentSort,
        ) = comments.selectOldest(videoId, newest)

        val timedCommentsFollow: StateFlow<Boolean> =
            playerPreferences.timedCommentsFollow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

        fun setTimedCommentsFollow(enabled: Boolean) {
            viewModelScope.launch { playerPreferences.setTimedCommentsFollow(enabled) }
        }

        fun selectTimedComments(
            videoId: String,
            orders: List<VideoCommentSort>,
        ) = comments.selectTimed(videoId, orders)

        fun loadCommentReplies(comment: Comment) {
            val videoId = _uiState.value.cachedVideo?.id ?: return
            comments.loadReplies(videoId, comment)
        }

        fun loadMoreCommentReplies(comment: Comment) {
            val videoId = _uiState.value.cachedVideo?.id ?: return
            comments.loadMoreReplies(videoId, comment)
        }

        fun toggleSkipSilence(isEnabled: Boolean) = settings.toggleSkipSilence(isEnabled)

        fun toggleVolumeNormalization(isEnabled: Boolean) = settings.toggleVolumeNormalization(isEnabled)
    }
