package io.github.aedev.flow.ui.screens.music.collection

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.ACCOUNT_LIBRARY_SONGS_ID
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.account.mergedCount
import io.github.aedev.flow.data.account.withAccountItems
import io.github.aedev.flow.data.engagement.LikedMediaUseCase
import io.github.aedev.flow.data.local.LikedVideosRepository
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.SavedPlaylistSyncStore
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.github.aedev.flow.data.music.model.toMusicTrack
import io.github.aedev.flow.data.playlist.PlaylistDetailsRequest
import io.github.aedev.flow.data.playlist.PlaylistFileCodec
import io.github.aedev.flow.data.playlist.PlaylistTransfer
import io.github.aedev.flow.data.playlist.inListOrder
import io.github.aedev.flow.data.recommendation.music.DailyMixStore
import io.github.aedev.flow.data.recommendation.music.graph.MusicGraphStore
import io.github.aedev.flow.data.video.BackgroundDownloadQueuer
import io.github.aedev.flow.data.video.downloader.collection.DownloadedCollections
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionUndo
import io.github.aedev.flow.ui.screens.music.MusicViewModel
import io.github.aedev.flow.ui.screens.music.saveMusicCollection
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.github.aedev.flow.utils.ThumbnailUrlResolver
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Optional
import javax.inject.Inject
import io.github.aedev.flow.data.music.PlaylistRepository as MusicLibrary

private const val REMOTE_TIMEOUT_MS = 12_000L
private const val TAG = "MusicCollectionVM"

// Liked music's next page is the account's, which the account library reads; YouTube Music has no token for it here.
private const val ACCOUNT_LIKES_CONTINUATION = "account-likes"
private const val SHARING_TIMEOUT_MS = 5_000L

/**
 * One album or playlist page. Each page has its own instance, keyed by the route's id, so Back
 * returns to a page as it was left, a slow load can never land on another page, and nothing here
 * keeps the music home loading behind it.
 */
@HiltViewModel
class MusicCollectionViewModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        savedStateHandle: SavedStateHandle,
        private val playlists: PlaylistRepository,
        private val dailyMixes: DailyMixStore,
        private val musicGraph: MusicGraphStore,
        private val likes: LikedVideosRepository,
        private val musicLibrary: MusicLibrary,
        private val likedMedia: LikedMediaUseCase,
        private val preferences: PlayerPreferences,
        private val transfer: PlaylistTransfer,
        private val queuer: BackgroundDownloadQueuer,
        private val collections: DownloadedCollections,
        private val syncState: SavedPlaylistSyncStore,
        accountLibrary: Optional<AccountLibrary> = Optional.empty(),
        accountPlaylists: Optional<AccountPlaylists> = Optional.empty(),
    ) : ViewModel() {
        private val account = accountLibrary.orElse(null)

        val collectionId: String = checkNotNull(savedStateHandle[MUSIC_COLLECTION_ARG])

        private val detailsRequest = PlaylistDetailsRequest(context)
        private val _state = MutableStateFlow(MusicCollectionUiState())
        val state: StateFlow<MusicCollectionUiState> = _state.asStateFlow()

        private val _messages = Channel<CollectionMessage>(Channel.BUFFERED)
        private val onAccount =
            MusicCollectionAccount(accountPlaylists.orElse(null), collectionId, viewModelScope, _state) { _messages.send(it) }

        /** Confirmations for the snackbar. */
        val messages: Flow<CollectionMessage> = _messages.receiveAsFlow()

        /** Your music playlists, for "Add all to playlist". */
        val mergeTargets: StateFlow<List<PlaylistInfo>> =
            playlists
                .getUserCreatedMusicPlaylistsFlow()
                .inListOrder(preferences.playlistListOrder)
                .map { list -> list.filterNot { it.id == collectionId } }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SHARING_TIMEOUT_MS), emptyList())

        val songSearch = MusicSongSearch(viewModelScope)

        /** The order the songs are shown in, remembered for this collection. */
        val sortOrder: StateFlow<MusicSortOrder> =
            preferences
                .playlistSortOrder(collectionId)
                .map { MusicSortOrder.fromStorage(it) ?: MusicSortOrder.COLLECTION }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(SHARING_TIMEOUT_MS), MusicSortOrder.COLLECTION)

        fun setSortOrder(order: MusicSortOrder) {
            viewModelScope.launch { preferences.setPlaylistSortOrder(collectionId, order.storageValue) }
        }

        private var loadJob: Job? = null
        private var moreJob: Job? = null
        private var graphRecorded = false

        internal val downloads = MusicCollectionDownloads(viewModelScope, collectionId, queuer, collections, _messages::send)

        internal val suggestions = MusicCollectionSuggestions(viewModelScope)

        fun requestSuggestions() = suggestions.requestOnce(trackIds())

        fun refreshSuggestions() = suggestions.refresh(trackIds())

        private fun trackIds(): List<String> =
            _state.value.details
                ?.tracks
                ?.map { it.videoId }
                .orEmpty()

        init {
            load()
        }

        /** Downloads every song here, all pages of them, or just [songs]; it carries on after the page closes. */
        fun download(songs: List<MusicTrack>? = null) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val details = if (songs == null) loadAll() else null
                val count = songs?.size ?: details?.tracks?.size ?: 0
                if (count == 0) return@launch
                _messages.send(CollectionMessage(pluralRes = R.plurals.songs_downloading, count = count, args = listOf(count)))
                if (songs != null) downloads.downloadSongs(songs) else details?.let { downloads.downloadAll(_state.value.kind, it) }
            }
        }

        fun retry() {
            _state.update { it.copy(isLoading = true, failed = false) }
            load()
        }

        /** The next page of a YouTube playlist; a failure keeps the token so the next call retries. */
        fun loadMore() {
            val details = _state.value.details ?: return
            val token = details.continuation ?: return
            if (token == ACCOUNT_LIKES_CONTINUATION || token == ACCOUNT_SONGS_CONTINUATION) {
                account?.loadMore(if (token == ACCOUNT_SONGS_CONTINUATION) AccountList.LIBRARY_SONGS else AccountList.LIKED_MUSIC)
                return
            }
            if (moreJob?.isActive == true) return
            moreJob =
                viewModelScope.launch(PerformanceDispatcher.networkIO) {
                    _state.update { it.copy(isLoadingMore = true, moreFailed = false) }
                    val page = YouTubeMusicService.fetchPlaylistContinuation(details.id, token)
                    _state.update { state ->
                        val current = state.details ?: return@update state
                        if (page == null) {
                            state.copy(isLoadingMore = false, moreFailed = true)
                        } else {
                            state.copy(details = current.appending(page.first, page.second), isLoadingMore = false)
                        }
                    }
                    val loaded = _state.value
                    if (page != null && loaded.isSaved && !loaded.isOwn) loaded.details?.let { storeSavedCopy(it) }
                }
        }

        /** Every song's name in one request, so a search covers songs whose page is not loaded yet. */
        fun loadSongList() {
            val details = _state.value.details ?: return
            if (details.continuation == null || _state.value.songList != SongList.NotAsked) return
            _state.update { it.copy(songList = SongList.Loading) }
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val songs = withTimeoutOrNull(REMOTE_TIMEOUT_MS) { YouTube.playlistSongList(details.id).getOrNull() }.orEmpty()
                val list = if (songs.isEmpty()) SongList.Unavailable else SongList.Ready(songs.map { it.toMusicTrack() })
                _state.update { it.copy(songList = list) }
            }
        }

        /** Every page of a YouTube playlist, for saving, downloading or queueing the whole of it. */
        suspend fun loadAll(): PlaylistDetails? {
            moreJob?.join()
            val loaded = _state.value.details ?: return null
            val readByAccount = loaded.continuation == ACCOUNT_LIKES_CONTINUATION || loaded.continuation == ACCOUNT_SONGS_CONTINUATION
            val details = if (readByAccount) loaded else loaded.withEveryPage()
            _state.update { it.copy(details = details) }
            return details
        }

        /** Saves the whole collection to the library, or takes a saved one out. Your own are never saved. */
        fun toggleSaved() {
            val state = _state.value
            if (state.canEdit || state.kind == MusicCollectionKind.DAILY_MIX || state.kind == MusicCollectionKind.LIKED) return
            onAccount.setInLibrary(!state.isKept)
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                runCatching {
                    if (state.isKept) {
                        playlists.unsaveExternalPlaylist(collectionId)
                        _state.update { it.copy(isSaved = false, kind = remoteKind(collectionId)) }
                        R.string.toast_removed_playlist_from_library
                    } else {
                        val complete = loadAll() ?: return@launch
                        playlists.saveMusicCollection(complete)
                        _state.update { it.copy(isSaved = true, kind = MusicCollectionKind.SAVED) }
                        R.string.toast_saved_playlist_to_music_library
                    }
                }.onFailure { Log.w(TAG, "Saving $collectionId failed", it) }
                    .getOrDefault(R.string.toast_failed_to_save_playlist)
                    .let { _messages.send(CollectionMessage(stringRes = it)) }
            }
        }

        /** Moves this stored playlist to the video library; the page stays open on it. */
        fun moveToVideos() {
            viewModelScope.launch {
                playlists.moveToLibrary(collectionId, isMusic = false)
                _messages.send(CollectionMessage(stringRes = R.string.playlist_moved_to_videos))
            }
        }

        /** Takes songs out of your playlist, or unlikes them from Liked music, with an Undo. */
        fun removeTracks(videoIds: Set<String>) {
            if (videoIds.isEmpty() || onAccount.remove(videoIds)) return
            if (collectionId == ACCOUNT_LIBRARY_SONGS_ID) {
                viewModelScope.launch { account?.remove(AccountList.LIBRARY_SONGS, videoIds) }
                return
            }
            val kind = _state.value.kind
            viewModelScope.launch(PerformanceDispatcher.diskIO) {
                val message =
                    when (kind) {
                        MusicCollectionKind.OWN -> {
                            val removed = playlists.takeVideosFromPlaylist(collectionId, videoIds)
                            if (removed.isEmpty()) return@launch
                            CollectionMessage(
                                pluralRes = R.plurals.songs_removed_from_playlist,
                                count = removed.size,
                                args = listOf(removed.size),
                                undo = QuickActionUndo.PlaylistRemoval(removed),
                            )
                        }

                        MusicCollectionKind.LIKED -> {
                            val removed = likedMedia.unlike(videoIds)
                            if (removed.isEmpty()) return@launch
                            CollectionMessage(
                                pluralRes = R.plurals.songs_unliked,
                                count = removed.size,
                                args = listOf(removed.size),
                                undo = QuickActionUndo.Unlike(removed),
                            )
                        }

                        else -> {
                            return@launch
                        }
                    }
                _messages.send(message)
            }
        }

        fun updateDetails(
            name: String,
            description: String,
            privacy: PlaylistPrivacy? = null,
        ) {
            if (!_state.value.isOwn) {
                onAccount.edit(name, description, privacy)
                return
            }
            viewModelScope.launch(PerformanceDispatcher.diskIO) {
                val isPrivate = playlists.getPlaylistEntity(collectionId)?.isPrivate ?: true
                playlists.updatePlaylistMetadata(collectionId, name, description, isPrivate)
            }
        }

        /** Makes [videoId]'s cover this playlist's, at full size; null goes back to the first song's. */
        fun setCover(videoId: String?) {
            val track =
                videoId?.let { id ->
                    _state.value.details
                        ?.tracks
                        ?.firstOrNull { it.videoId == id } ?: return
                }
            viewModelScope.launch {
                playlists.setCustomCover(
                    collectionId,
                    track?.let { ThumbnailUrlResolver.resolveMusicThumbnail(it.videoId, it.thumbnailUrl) },
                )
            }
        }

        fun setCoverImage(image: Uri) {
            viewModelScope.launch {
                if (!playlists.setCustomCoverImage(collectionId, image)) {
                    _messages.send(CollectionMessage(stringRes = R.string.playlist_cover_image_failed))
                }
            }
        }

        /** Deletes your playlist; the page closes itself once it is gone. */
        fun delete() {
            if (onAccount.delete() || !_state.value.isOwn) return
            _state.update { it.copy(isDeleted = true) }
            loadJob?.cancel()
            viewModelScope.launch(PerformanceDispatcher.diskIO) {
                playlists.deletePlaylist(collectionId)
                _messages.send(CollectionMessage(stringRes = R.string.toast_playlist_deleted))
            }
        }

        /** A Daily Mix changes as you listen; this keeps today's songs as a playlist of your own. */
        fun saveAsPlaylist() {
            val details = _state.value.details ?: return
            if (_state.value.kind != MusicCollectionKind.DAILY_MIX || details.tracks.isEmpty()) return
            viewModelScope.launch(PerformanceDispatcher.diskIO) {
                val saved =
                    runCatching {
                        playlists.importPlaylist(
                            details.title,
                            details.description.orEmpty(),
                            details.tracks.map { it.toStoredVideo() },
                            isMusic = true,
                        )
                    }.isSuccess
                _messages.send(
                    if (saved) {
                        CollectionMessage(stringRes = R.string.daily_mix_saved_as_playlist, args = listOf(details.title))
                    } else {
                        CollectionMessage(stringRes = R.string.toast_failed_to_save_playlist)
                    },
                )
            }
        }

        /** The name offered when the viewer saves this collection as a file. */
        val exportFileName: String get() =
            PlaylistFileCodec.fileName(
                _state.value.details
                    ?.title
                    .orEmpty(),
            )

        /** Saves every song, all pages of them, as a music playlist file in [target]. */
        fun exportTo(target: Uri) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val details = loadAll()
                val saved =
                    details != null &&
                        transfer.writeTo(target, details.title, details.description.orEmpty(), fileVideos(details), isMusic = true)
                _messages.send(CollectionMessage(stringRes = if (saved) R.string.playlist_exported else R.string.playlist_export_failed))
            }
        }

        /** This collection as a file another app can read, or null when it could not be written. */
        suspend fun shareableFile(): Uri? {
            val details = loadAll() ?: return null
            return transfer.shareableCopy(details.title, details.description.orEmpty(), fileVideos(details), isMusic = true)
        }

        private fun fileVideos(details: PlaylistDetails) =
            details.tracks.map { track -> track.toStoredVideo().copy(addedAtInPlaylist = _state.value.addedAt[track.videoId]) }

        fun reorder(orderedVideoIds: List<String>) {
            if (onAccount.reorder(orderedVideoIds) || !_state.value.isOwn) return
            viewModelScope.launch(PerformanceDispatcher.diskIO) { playlists.reorderVideosInPlaylist(collectionId, orderedVideoIds) }
        }

        /** Adds a song found in the catalogue to your playlist; the list shows it as the database does. */
        fun addTrack(track: MusicTrack) {
            if (onAccount.add(track) || !_state.value.isOwn) return
            viewModelScope.launch(PerformanceDispatcher.diskIO) {
                val added = runCatching { playlists.addVideoToPlaylist(collectionId, track.toStoredVideo()) }.isSuccess
                if (added) suggestions.drop(track.videoId)
                _messages.send(
                    CollectionMessage(stringRes = if (added) R.string.toast_added_to_playlist else R.string.toast_failed_to_add_track),
                )
            }
        }

        /** Adds [songs] to another of your playlists; null means every song here, all pages of it. */
        fun addTo(
            target: PlaylistInfo,
            songs: List<MusicTrack>? = null,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val tracks = songs ?: loadAll()?.tracks.orEmpty()
                copyTracksToPlaylist(playlists, target, tracks)?.let { _messages.send(it) }
            }
        }

        /** Makes a music playlist and copies [songs] onto it; null means every song here. */
        fun createAndAdd(
            name: String,
            description: String,
            songs: List<MusicTrack>? = null,
        ) {
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val tracks = songs ?: loadAll()?.tracks.orEmpty()
                onAccount.copyToNew(name, description, tracks)?.let { return@launch _messages.send(it) }
                val target = createMusicPlaylist(playlists, name, description)
                if (target == null) {
                    _messages.send(CollectionMessage(stringRes = R.string.toast_failed_to_merge_playlist))
                    return@launch
                }
                copyTracksToPlaylist(playlists, target, tracks)?.let { _messages.send(it) }
            }
        }

        private fun load() {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch(PerformanceDispatcher.diskIO) {
                    when {
                        collectionId == PlaylistRepository.LIKED_MUSIC_ID -> observeLiked()
                        collectionId == ACCOUNT_LIBRARY_SONGS_ID && account != null -> account.observeLibrarySongs(context, _state)
                        collectionId.startsWith(MusicViewModel.DAILY_MIX_ID_PREFIX) -> loadDailyMix()
                        else -> loadStoredOrRemote()
                    }
                }
        }

        /** Liked music, live: newest like first, with the details the favorites store kept. */
        private suspend fun observeLiked() {
            val title = context.getString(R.string.liked_music_playlist)
            val onAccount = account?.read(AccountList.LIKED_MUSIC) ?: flowOf(AccountListRead())
            combine(likes.getLikedMusicFlow(), musicLibrary.favorites, onAccount) { liked, favorites, accountLikes ->
                val tracks =
                    likedMusicTracks(liked, favorites).withAccountItems(accountLikes.videos.map { it.toMusicTrack() }, MusicTrack::videoId)
                PlaylistDetails(
                    id = collectionId,
                    title = title,
                    thumbnailUrl = tracks.firstOrNull()?.thumbnailUrl.orEmpty(),
                    author = "",
                    trackCount = mergedCount(tracks.size, accountLikes),
                    tracks = tracks,
                    continuation = ACCOUNT_LIKES_CONTINUATION.takeIf { accountLikes.hasMore },
                ) to liked.associate { it.videoId to it.likedAt }
            }.collect { (details, likedAt) ->
                _state.update { it.copy(kind = MusicCollectionKind.LIKED, details = details, addedAt = likedAt, isLoading = false) }
            }
        }

        /** A playlist saved only to Videos opens from YouTube here, and saving it moves it to Music. */
        private suspend fun loadStoredOrRemote() {
            val stored = playlists.getPlaylistEntity(collectionId)
            when {
                stored?.isUserCreated == true -> observeStored(MusicCollectionKind.OWN)
                stored != null && stored.isMusic -> loadSaved()
                else -> loadRemote()
            }
        }

        /** Your own playlist, live from the database: edits, adds and removals show at once. */
        private suspend fun observeStored(kind: MusicCollectionKind) {
            combine(
                playlists.observePlaylistEntity(collectionId),
                playlists.getPlaylistVideosWithAddedAtFlow(collectionId).onEach { detailsRequest.onRows(collectionId, it) },
            ) { entity, videos -> entity?.let { storedCollection(it, videos, context.getString(R.string.you)) } }
                .collect { collection ->
                    if (collection == null) {
                        _state.update { it.copy(isLoading = false, failed = true) }
                    } else {
                        _state.update {
                            it.copy(
                                kind = kind,
                                details = collection.details,
                                addedAt = collection.addedAt,
                                isLoading = false,
                                failed = false,
                                automaticCover = collection.automaticCover,
                                customCover = collection.customCover,
                            )
                        }
                    }
                }
        }

        /**
         * A saved album or playlist opens from the saved copy at once, so it works offline, then
         * refreshes from YouTube once. A change on the first page loads every page, at most once per
         * [SavedCopyTtl], and only a complete load replaces the saved songs.
         */
        private suspend fun loadSaved() {
            val entity = playlists.getPlaylistEntity(collectionId) ?: return loadRemote()
            val videos = playlists.getPlaylistVideosWithAddedAtFlow(collectionId).first()
            val saved = storedCollection(entity, videos, author = "")
            _state.update {
                it.copy(
                    kind = MusicCollectionKind.SAVED,
                    details = saved.details,
                    addedAt = saved.addedAt,
                    isLoading = false,
                    isSaved = true,
                )
            }
            val remote = fetchRemote() ?: return
            _state.update { it.copy(details = remote) }
            recordInGraph(remote)
            val savedIds = videos.map { it.id }
            val complete =
                when {
                    remote.continuation == null -> remote
                    needsFullRefresh(savedIds, remote, lastSyncedAt(), System.currentTimeMillis()) -> loadAll()
                    else -> null
                }
            if (complete != null) storeSavedCopy(complete)
        }

        /** Makes the saved songs those of [complete], which has to be the whole playlist. */
        private suspend fun storeSavedCopy(complete: PlaylistDetails) {
            if (complete.continuation != null) return
            runCatching {
                savedCopyRefresh(playlists.getPlaylistVideoIds(collectionId), complete)?.let { tracks ->
                    playlists.syncSavedPlaylistVideos(collectionId, tracks.map { it.toStoredVideo() })
                }
                syncState.markSynced(collectionId, System.currentTimeMillis())
            }.onFailure { Log.w(TAG, "Saved copy of $collectionId not refreshed", it) }
        }

        private suspend fun lastSyncedAt(): Long? =
            runCatching { syncState.syncedAt(collectionId) }
                .onFailure { Log.w(TAG, "Last refresh of $collectionId unreadable", it) }
                .getOrNull()

        private suspend fun loadRemote() {
            val remote = (fetchRemote() ?: collections.offline(collectionId)?.toPlaylistDetails())?.withWholeCount()
            if (remote == null) {
                _state.update { it.copy(isLoading = false, failed = true) }
                return
            }
            _state.update {
                it.copy(kind = remoteKind(collectionId), details = remote, isLoading = false, failed = false)
            }
            onAccount.check()
            recordInGraph(remote)
        }

        /**
         * With an account, the header counts the whole playlist from its first page, as a signed-in library's long lists
         * (Liked Music) otherwise read 100 until scrolled.
         */
        private fun PlaylistDetails.withWholeCount(): PlaylistDetails =
            if (account == null) this else copy(trackCount = maxOf(trackCount, totalTrackCount ?: 0))

        private fun loadDailyMix() {
            val index = collectionId.removePrefix(MusicViewModel.DAILY_MIX_ID_PREFIX).toIntOrNull()
            val section = index?.let { dailyMixes.mixes.value.getOrNull(it) }
            if (section == null || section.tracks.isEmpty()) {
                _state.update { it.copy(isLoading = false, failed = true) }
                return
            }
            val details =
                PlaylistDetails(
                    id = collectionId,
                    title = section.title,
                    thumbnailUrl = section.thumbnailUrl ?: section.tracks.first().thumbnailUrl,
                    author = "",
                    trackCount = section.tracks.size,
                    description = context.getString(R.string.daily_mix_page_description),
                    tracks = section.tracks,
                )
            _state.update { it.copy(kind = MusicCollectionKind.DAILY_MIX, details = details, isLoading = false) }
        }

        private suspend fun fetchRemote(): PlaylistDetails? =
            runCatching {
                withTimeoutOrNull(REMOTE_TIMEOUT_MS) { YouTubeMusicService.fetchPlaylistDetails(collectionId) }
            }.onFailure { Log.w(TAG, "Remote load failed for $collectionId", it) }
                .getOrNull()

        /** Albums and curated playlists teach the music graph, once per page. */
        private suspend fun recordInGraph(details: PlaylistDetails) {
            if (graphRecorded) return
            graphRecorded = true
            runCatching {
                when {
                    collectionId.startsWith("MPREb") -> musicGraph.recordAlbum(details)
                    !collectionId.startsWith("RD") && !collectionId.startsWith("OLAK") -> musicGraph.recordPlaylist(details)
                }
            }.onFailure { Log.w(TAG, "Music graph write failed for $collectionId", it) }
        }
    }

/** The route argument the page reads its id from. */
const val MUSIC_COLLECTION_ARG = "playlistId"
