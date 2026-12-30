package io.github.aedev.flow.ui.screens.playlists

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.AccountWatchLater
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.engagement.LikedMediaUseCase
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.PlaylistSwipes
import io.github.aedev.flow.data.local.SavedPlaylistSyncStore
import io.github.aedev.flow.data.local.WatchLaterCleanup
import io.github.aedev.flow.data.local.dao.DownloadCollectionSummary
import io.github.aedev.flow.data.migration.WatchLaterMetadataMigrator
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.music.model.toVideo
import io.github.aedev.flow.data.playlist.PlaylistDetailsRequest
import io.github.aedev.flow.data.playlist.PlaylistFileCodec
import io.github.aedev.flow.data.playlist.PlaylistTransfer
import io.github.aedev.flow.data.playlist.inListOrder
import io.github.aedev.flow.data.repository.PlaylistQueueSources
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.data.repository.YouTubeRepository
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.data.video.DownloadBatch
import io.github.aedev.flow.data.video.DownloadBatchQuality
import io.github.aedev.flow.data.video.downloader.collection.DownloadedCollections
import io.github.aedev.flow.data.video.downloader.collection.OfflineCollection
import io.github.aedev.flow.innertube.pages.YouTubeAlertException
import io.github.aedev.flow.player.queue.QueuePageSource
import io.github.aedev.flow.ui.components.library.PlaylistSortOrder
import io.github.aedev.flow.ui.components.library.sortedForPlaylist
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionUndo
import io.github.aedev.flow.utils.NetworkState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

private const val SHARING_TIMEOUT_MS = 5_000L

@HiltViewModel
class PlaylistDetailViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val repository: PlaylistRepository,
        private val youTubeRepository: YouTubeRepository,
        private val playlistRepository: YouTubePlaylistRepository,
        private val playerPreferences: PlayerPreferences,
        private val downloadQueuer: BackgroundDownloadQueuer,
        private val watchLaterMetadataMigrator: WatchLaterMetadataMigrator,
        private val watchLaterCleanup: WatchLaterCleanup,
        accountWatchLater: AccountWatchLater,
        private val transfer: PlaylistTransfer,
        private val likedVideos: LikedVideosRepository,
        private val likedMedia: LikedMediaUseCase,
        private val collections: DownloadedCollections,
        savedPlaylistChecks: SavedPlaylistSyncStore,
        private val queueSources: PlaylistQueueSources,
        savedStateHandle: SavedStateHandle,
        accountLibrary: Optional<AccountLibrary> = Optional.empty(),
        accountPlaylists: Optional<AccountPlaylists> = Optional.empty(),
    ) : ViewModel() {
        private val accountItems = PlaylistAccountItems(accountLibrary.orElse(null), viewModelScope, accountWatchLater)

        val playlistId: String = checkNotNull(savedStateHandle["playlistId"])
        private val sharing = SharingStarted.WhileSubscribed(stopTimeoutMillis = SHARING_TIMEOUT_MS)

        private val _uiState = MutableStateFlow(PlaylistDetailUiState())
        val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

        private val _messages = Channel<PlaylistUiMessage>(Channel.BUFFERED)
        val messages: Flow<PlaylistUiMessage> = _messages.receiveAsFlow()

        val sortOrder: StateFlow<PlaylistSortOrder> =
            combine(
                playerPreferences.playlistSortOrder(playlistId),
                _uiState.map { it.isLocalPlaylist to it.isLikes }.distinctUntilChanged(),
            ) { stored, (isLocal, isLikes) ->
                PlaylistSortOrder
                    .fromStorageValue(stored)
                    .takeIf { it in PlaylistSortOrder.availableFor(isLocal, isLikes) } ?: PlaylistSortOrder.defaultFor(isLikes)
            }.stateIn(viewModelScope, sharing, PlaylistSortOrder.MANUAL)

        val playlistSwipes: StateFlow<PlaylistSwipes> =
            playerPreferences.playlistSwipeActions.stateIn(viewModelScope, sharing, PlaylistSwipes())

        val sortedVideos: StateFlow<List<Video>> =
            combine(_uiState.map { it.videos to it.addedAbout }, sortOrder) { (videos, addedAbout), order ->
                videos.sortedForPlaylist(order, addedAbout)
            }.flowOn(Dispatchers.Default)
                .stateIn(viewModelScope, sharing, emptyList())

        val userCreatedPlaylists: StateFlow<List<PlaylistInfo>> =
            repository
                .getUserCreatedVideoPlaylistsFlow()
                .inListOrder(playerPreferences.playlistListOrder)
                .stateIn(viewModelScope, sharing, emptyList())

        private val remote = RemotePlaylistSession(viewModelScope, playlistId, playlistRepository, _uiState)
        private val accountEdits =
            PlaylistAccountEdits(accountPlaylists.orElse(null), playlistId, viewModelScope, _uiState, remote::edited) { _messages.send(it) }

        private val downloads =
            PlaylistDownloads(
                viewModelScope,
                playlistId,
                downloadQueuer,
                playlistRepository,
                collections,
                playerPreferences,
                _messages::send,
            )

        private val library =
            PlaylistLibraryActions(playlistId, repository, _uiState, ::loadedState, _messages::send, accountEdits::copyToNew)

        private val savedRefresh = SavedPlaylistRefresh(playlistId, repository, playlistRepository, savedPlaylistChecks)

        private val stubEnrichment = PlaylistStubEnrichment(viewModelScope, youTubeRepository, likedVideos)
        private val detailsRequest = PlaylistDetailsRequest(context)

        /** This playlist as a downloaded collection, or null when it was never downloaded as one. */
        val downloadedCollection: StateFlow<DownloadCollectionSummary?> get() = downloads.downloaded

        /** The running or just-finished "Download all" for this playlist. */
        val downloadBatch: StateFlow<DownloadBatch?> get() = downloads.batch

        /** The download waiting for its quality; see [PlaylistDownloads.start]. */
        internal val downloadChoice: StateFlow<PlaylistDownloadChoice?> get() = downloads.choice

        fun confirmDownload(quality: DownloadBatchQuality) = viewModelScope.launch { downloads.confirm(quality) }

        fun dismissDownloadChoice() = downloads.dismissChoice()

        /** Videos added to this downloaded playlist since it was last downloaded. */
        val newSinceDownload: StateFlow<Int> =
            downloads.newVideos(
                _uiState
                    .map { state ->
                        state.videos.takeUnless { state.isLoading || state.hasMorePages }
                    }.distinctUntilChanged(),
            )

        fun downloadNew() {
            viewModelScope.launch { downloads.downloadNew(loadedState()) }
        }

        init {
            loadPlaylist()
            viewModelScope.launch {
                accountLibrary.orElse(null)?.returns?.collectLatest {
                    _uiState.subscriptionCount.first { it > 0 }
                    if (_uiState.value.isAccountOwn) remote.refresh()
                }
            }
        }

        fun setSortOrder(order: PlaylistSortOrder) {
            if (order != PlaylistSortOrder.MANUAL) remote.loadAll()
            viewModelScope.launch {
                playerPreferences.setPlaylistSortOrder(playlistId, order.storageValue)
            }
        }

        /** Reads the account's own playlist again, for a pull on its page; null on any other page. */
        internal fun refreshOwn(state: PlaylistDetailUiState): (suspend () -> Unit)? = if (state.isAccountOwn) remote::refresh else null

        fun retry() {
            _uiState.update { it.copy(isLoading = true, errorMessage = null, isGone = false) }
            loadPlaylist()
        }

        /** Loads the next page of a YouTube playlist, or of the account's list merged in, as the list nears the end. */
        fun loadMore() {
            if (!accountItems.loadMore()) remote.loadMore()
        }

        /** Loads every page of a YouTube playlist, for a feature that needs the whole list. */
        fun loadAll() {
            remote.loadAll()
        }

        fun saveToLibrary() = viewModelScope.launch { library.save() }

        /** Makes [videoId]'s thumbnail this playlist's cover; null goes back to the first video's. */
        fun setCover(videoId: String?) {
            val video = videoId?.let { id -> _uiState.value.videos.firstOrNull { it.id == id } ?: return }
            viewModelScope.launch { repository.setCustomCover(playlistId, video?.thumbnailUrl) }
        }

        fun setCoverImage(image: Uri) {
            viewModelScope.launch {
                if (!repository.setCustomCoverImage(playlistId, image)) {
                    _messages.send(PlaylistUiMessage(stringRes = R.string.playlist_cover_image_failed))
                }
            }
        }

        /** Moves this stored playlist between the video and music libraries. */
        fun moveToOtherLibrary() = viewModelScope.launch { library.moveToOther() }

        fun unsaveFromLibrary() = viewModelScope.launch { library.unsave() }

        fun removeVideo(videoId: String) = removeVideos(setOf(videoId))

        fun removeVideos(videoIds: Set<String>) {
            if (videoIds.isEmpty() || accountEdits.remove(videoIds)) return
            if (_uiState.value.isLikes) {
                unlikeVideos(videoIds)
                return
            }
            accountItems.removeFromAccount(videoIds)
            viewModelScope.launch {
                val removed = repository.takeVideosFromPlaylist(playlistId, videoIds)
                if (removed.isEmpty()) return@launch
                _messages.send(
                    PlaylistUiMessage(
                        pluralRes = R.plurals.playlist_videos_removed,
                        count = removed.size,
                        args = listOf(removed.size),
                        undo = QuickActionUndo.PlaylistRemoval(removed),
                    ),
                )
            }
        }

        private fun unlikeVideos(videoIds: Set<String>) {
            viewModelScope.launch {
                val removed = likedMedia.unlike(videoIds)
                if (removed.isEmpty()) return@launch
                _messages.send(
                    PlaylistUiMessage(
                        pluralRes = R.plurals.liked_videos_removed,
                        count = removed.size,
                        args = listOf(removed.size),
                        undo = QuickActionUndo.Unlike(removed),
                    ),
                )
            }
        }

        fun reorderVideos(orderedVideoIds: List<String>) {
            if (accountEdits.reorder(orderedVideoIds)) return
            viewModelScope.launch {
                repository.reorderVideosInPlaylist(playlistId, orderedVideoIds)
            }
        }

        fun updatePlaylist(
            name: String,
            description: String,
            privacy: PlaylistPrivacy? = null,
        ) {
            if (accountEdits.edit(name, description, privacy)) return
            viewModelScope.launch {
                repository.updatePlaylistMetadata(playlistId, name, description, _uiState.value.isPrivate)
                _uiState.update { it.copy(playlistName = name, description = description) }
            }
        }

        fun deletePlaylist() {
            if (accountEdits.delete()) return
            viewModelScope.launch {
                repository.deletePlaylist(playlistId)
            }
        }

        fun mergeIntoPlaylist(targetPlaylistId: String) = viewModelScope.launch { library.mergeInto(targetPlaylistId) }

        /** Makes a video playlist and copies every video here onto it. */
        fun createAndMerge(
            name: String,
            description: String,
        ) = viewModelScope.launch { library.createAndMerge(name, description) }

        /** The name offered when the viewer saves this playlist as a file. */
        val exportFileName: String get() = PlaylistFileCodec.fileName(_uiState.value.playlistName)

        fun exportTo(target: Uri) {
            viewModelScope.launch {
                val state = _uiState.value
                val saved = transfer.writeTo(target, state.playlistName, state.description, state.videos)
                val leftOut = PlaylistFileCodec.leftOut(state.videos)
                _messages.send(
                    when {
                        !saved -> {
                            PlaylistUiMessage(stringRes = R.string.playlist_export_failed)
                        }

                        leftOut > 0 -> {
                            PlaylistUiMessage(
                                pluralRes = R.plurals.playlist_exported_left_out,
                                count = leftOut,
                                args = listOf(leftOut),
                            )
                        }

                        else -> {
                            PlaylistUiMessage(stringRes = R.string.playlist_exported)
                        }
                    },
                )
            }
        }

        /** This playlist as a file another app can read, or null when it could not be written. */
        suspend fun shareableFile(): Uri? {
            val state = _uiState.value
            return transfer.shareableCopy(state.playlistName, state.description, state.videos)
        }

        /** The videos a "Download all" starts with unpicked, once the first page is in; null for an empty playlist. */
        suspend fun downloadLeftOut(): Set<String>? {
            remote.loadAll()
            return downloads.leftOutLastTime(_uiState.first { !it.isLoading })
        }

        /** Downloads every video but [leftOut], including pages still loading. */
        fun downloadAllExcept(leftOut: Set<String>) {
            viewModelScope.launch {
                val state = loadedState()
                downloads.start(state, state.videos.mapTo(HashSet()) { it.id } - leftOut)
            }
        }

        /** Downloads the [picked] videos as the playlist; see [PlaylistDownloads.start]. */
        fun downloadVideos(picked: Set<String>) {
            viewModelScope.launch { downloads.start(loadedState(), picked) }
        }

        /**
         * Where a queue started from the first [loadedCount] videos finds the rest, or null when it
         * already holds the whole playlist.
         */
        fun queueSource(loadedCount: Int): QueuePageSource? =
            remote.tokenAfter(loadedCount)?.let { queueSources.playlistPages(playlistId, it) }

        private suspend fun loadedState(): PlaylistDetailUiState {
            _uiState.first { !it.isLoading }
            remote.awaitAll()
            return _uiState.value
        }

        private fun loadPlaylist() {
            viewModelScope.launch {
                if (playlistId == PlaylistRepository.WATCH_LATER_ID) {
                    loadWatchLater()
                    return@launch
                }
                if (playlistId == PlaylistRepository.LIKED_VIDEOS_ID) {
                    loadLikedVideos()
                    return@launch
                }

                val localInfo = repository.getPlaylistInfo(playlistId)
                if (localInfo != null) {
                    loadLocalPlaylist(localInfo)
                } else {
                    loadRemotePlaylist()
                }
            }
        }

        private suspend fun loadWatchLater() {
            _uiState.update {
                it.copy(
                    playlistName = context.getString(R.string.watch_later),
                    description = "",
                    isPrivate = true,
                    isLocalPlaylist = true,
                    isSaved = false,
                    isWatchLater = true,
                    isLoading = false,
                    errorMessage = null,
                )
            }
            var migrationStarted = false
            accountItems.merged(AccountList.WATCH_LATER, repository.getVideoOnlyWatchLaterFlow()) { it }.collect { (videos, merged) ->
                _uiState.update { it.showing(merged) }
                if (!migrationStarted && videos.isNotEmpty()) {
                    migrationStarted = true
                    viewModelScope.launch { watchLaterMetadataMigrator.migrate(videos) }
                    viewModelScope.launch { sweepWatched(videos) }
                }
                detailsRequest.onRows(PlaylistRepository.WATCH_LATER_ID, videos)
            }
        }

        private suspend fun loadLikedVideos() {
            _uiState.update {
                it.copy(
                    playlistName = context.getString(R.string.liked_videos_playlist),
                    description = "",
                    isPrivate = true,
                    isLocalPlaylist = true,
                    isSaved = false,
                    isLikes = true,
                    isLoading = false,
                    errorMessage = null,
                )
            }
            val likes =
                accountItems.merged(AccountList.LIKED_VIDEOS, likedVideos.getLikedVideosFlow()) {
                    it.map { like ->
                        like.toPlaylistVideo()
                    }
                }
            likes.collect { (likes, merged) ->
                _uiState.update { it.showing(merged) }
                stubEnrichment.completeLikeDetails(likes)
            }
        }

        private suspend fun sweepWatched(videos: List<Video>) {
            val removed = watchLaterCleanup.sweep(videos)
            if (removed.isEmpty()) return
            _messages.send(
                PlaylistUiMessage(
                    pluralRes = R.plurals.watch_later_watched_removed,
                    count = removed.size,
                    args = listOf(removed.size),
                    undo = QuickActionUndo.PlaylistRemoval(removed),
                ),
            )
        }

        private suspend fun loadLocalPlaylist(localInfo: PlaylistInfo) {
            val isSaved = repository.isExternalPlaylistSaved(playlistId)
            val isMusic = repository.getPlaylistEntity(playlistId)?.isMusic
            _uiState.update {
                it.copy(
                    playlistName = localInfo.name,
                    description = localInfo.description,
                    isPrivate = localInfo.isPrivate,
                    thumbnailUrl = localInfo.thumbnailUrl,
                    isLocalPlaylist = true,
                    isSaved = isSaved,
                    isInMusicLibrary = isMusic.takeIf { playlistId != PlaylistRepository.SAVED_SHORTS_ID },
                    isWatchLater = false,
                    isLoading = false,
                    errorMessage = null,
                )
            }
            if (isSaved) {
                refreshSavedPlaylist()
            }
            coroutineScope {
                launch {
                    repository
                        .observePlaylistEntity(playlistId)
                        .map { it?.customCover }
                        .distinctUntilChanged()
                        .collect { cover -> _uiState.update { it.copy(customCover = cover) } }
                }
                repository.getPlaylistVideosWithAddedAtFlow(playlistId).collect { videos ->
                    _uiState.update { it.copy(videos = videos) }
                    detailsRequest.onRows(playlistId, videos)
                }
            }
        }

        private suspend fun loadRemotePlaylist() {
            // A downloaded playlist shows from the device at once, and stays that way without a network.
            val offline = collections.offline(playlistId)?.takeIf { it.videos.isNotEmpty() }
            if (offline != null) {
                showOffline(offline)
                // The live list replaces the download only once it is whole, so the list never shrinks.
                if (NetworkState.isOnline(context)) playlistRepository.complete(playlistId)?.let(remote::start)
                return
            }
            val first =
                playlistRepository.cachedComplete(playlistId)?.let { Result.success(it) }
                    ?: playlistRepository.firstPageResult(playlistId)
            val page = first.getOrNull()
            if (page != null) {
                remote.start(page)
                accountEdits.check()
                val sorted =
                    PlaylistSortOrder.fromStorageValue(playerPreferences.playlistSortOrder(playlistId).first()) != PlaylistSortOrder.MANUAL
                if (sorted || collections.collection(playlistId) != null) remote.loadAll()
                return
            }

            val musicDetails = runCatching { YouTubeMusicService.fetchPlaylistDetails(playlistId) }.getOrNull()
            if (musicDetails != null) {
                _uiState.update {
                    it.copy(
                        playlistName = musicDetails.title,
                        ownerName = musicDetails.author.takeIf(String::isNotBlank),
                        description = musicDetails.description.orEmpty(),
                        isPrivate = false,
                        videos = musicDetails.tracks.map { track -> track.toVideo().copy(isMusic = true) },
                        thumbnailUrl = musicDetails.thumbnailUrl,
                        isLocalPlaylist = false,
                        isSaved = false,
                        isFromMusic = true,
                        isWatchLater = false,
                        isLoading = false,
                        errorMessage = null,
                    )
                }
                return
            }

            val refusal = first.exceptionOrNull() as? YouTubeAlertException
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage =
                        when {
                            refusal == null -> context.getString(R.string.playlist_load_failed)
                            refusal.alert.isBlank() -> context.getString(R.string.youtube_page_unavailable)
                            else -> refusal.alert
                        },
                    isGone = refusal != null,
                )
            }
        }

        private fun showOffline(offline: OfflineCollection) {
            _uiState.update {
                it.copy(
                    playlistName = offline.collection.title,
                    ownerName = offline.collection.author.takeIf(String::isNotBlank),
                    videos = offline.videos,
                    thumbnailUrl = offline.collection.thumbnailUrl,
                    isLoading = false,
                    errorMessage = null,
                )
            }
        }

        private fun refreshSavedPlaylist() {
            viewModelScope.launch {
                val header = savedRefresh.run() ?: return@launch
                _uiState.update { state ->
                    state.copy(
                        playlistName = header.title.ifBlank { state.playlistName },
                        ownerName = header.ownerName ?: state.ownerName,
                        description = header.description.ifBlank { state.description },
                        thumbnailUrl = header.thumbnailUrl.ifBlank { state.thumbnailUrl },
                        hidesUnavailable = header.hidesUnavailable,
                    )
                }
            }
        }
    }
