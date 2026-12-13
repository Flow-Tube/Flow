package io.github.aedev.flow.ui.screens.playlists

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.playlist.PlaylistImport
import io.github.aedev.flow.data.playlist.PlaylistListOrder
import io.github.aedev.flow.data.playlist.PlaylistTransfer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Optional
import javax.inject.Inject

@HiltViewModel
class PlaylistsViewModel
    @Inject
    constructor(
        private val repository: PlaylistRepository,
        private val transfer: PlaylistTransfer,
        private val preferences: PlayerPreferences,
        accountLibrary: Optional<AccountLibrary> = Optional.empty(),
        accountPlaylists: Optional<AccountPlaylists> = Optional.empty(),
    ) : ViewModel() {
        private val account = accountLibrary.orElse(null)
        private val accountEdits = accountPlaylists.orElse(null)

        private val _uiState = MutableStateFlow(PlaylistsUiState(isLoading = true))
        val uiState: StateFlow<PlaylistsUiState> = _uiState.asStateFlow()

        private val sharing = SharingStarted.WhileSubscribed(5_000)

        val listOrder: StateFlow<PlaylistListOrder> =
            preferences.playlistListOrder.stateIn(viewModelScope, sharing, PlaylistListOrder.NEWEST)

        val compactLayout: StateFlow<Boolean> = preferences.playlistsCompactLayout.stateIn(viewModelScope, sharing, false)

        /** The account's YouTube playlists, listed with Flow's own; empty without an account. */
        val accountVideoPlaylists: StateFlow<List<AccountLibraryPlaylist>> = accountPlaylists(music = false)

        val accountMusicPlaylists: StateFlow<List<AccountLibraryPlaylist>> = accountPlaylists(music = true)

        private fun accountPlaylists(music: Boolean): StateFlow<List<AccountLibraryPlaylist>> =
            (account?.playlists(music) ?: flowOf(emptyList())).stateIn(viewModelScope, sharing, emptyList())

        /** Null until read, so the page never flashes Videos before switching to a remembered Music. */
        val showMusic: StateFlow<Boolean?> = preferences.playlistsShowMusic.stateIn(viewModelScope, sharing, null)

        init {
            observePlaylists()
        }

        private fun observePlaylists() {
            viewModelScope.launch {
                launch {
                    repository.getUserCreatedVideoPlaylistsFlow().collect { playlists ->
                        _uiState.update { it.copy(isLoading = false, playlists = playlists) }
                    }
                }
                launch {
                    repository.getSavedVideoPlaylistsFlow().collect { savedPlaylists ->
                        _uiState.update { it.copy(savedPlaylists = savedPlaylists) }
                    }
                }
            }
        }

        fun createPlaylist(
            name: String,
            description: String,
        ) {
            viewModelScope.launch {
                repository.createPlaylist(
                    playlistId = System.currentTimeMillis().toString(),
                    name = name,
                    description = description,
                    isPrivate = true,
                )
            }
        }

        /** Imports the playlist files or zips at [sources]; the result says what to tell the viewer and where to go. */
        suspend fun importPlaylists(
            sources: List<Uri>,
            fallbackName: String,
        ): PlaylistImport = transfer.importAll(sources, fallbackName)

        /** Saves every playlist into [target] as one zip; null when it could not be written, else how many it holds. */
        suspend fun exportAll(target: Uri): Int? = transfer.writeLibraryTo(target)

        fun setListOrder(order: PlaylistListOrder) {
            viewModelScope.launch { preferences.setPlaylistListOrder(order) }
        }

        fun setCompactLayout(compact: Boolean) {
            viewModelScope.launch { preferences.setPlaylistsCompactLayout(compact) }
        }

        fun setShowMusic(showMusic: Boolean) {
            viewModelScope.launch { preferences.setPlaylistsShowMusic(showMusic) }
        }

        fun reorderPlaylists(orderedIds: List<String>) {
            viewModelScope.launch { repository.reorderPlaylists(orderedIds) }
        }

        /** Makes the playlist on the account when there is one; [inFlow] makes it in Flow without one, or if YouTube refused. */
        fun createOnAccount(
            name: String,
            description: String,
            music: Boolean,
            inFlow: () -> Unit,
        ) {
            val account = accountEdits ?: return inFlow()
            viewModelScope.launch { if (account.create(name, description, music, emptyList()) == null) inFlow() }
        }

        /**
         * Makes [playlist] on the account with the same name, description and songs in their order, then deletes Flow's
         * copy, which only happens once YouTube has made it. Songs from the device stay behind, as YouTube cannot hold them.
         */
        fun moveToAccount(
            playlist: PlaylistInfo,
            music: Boolean,
            onDone: (moved: Boolean) -> Unit,
        ) {
            val account = accountEdits ?: return
            viewModelScope.launch {
                val videoIds =
                    repository
                        .getPlaylistVideosFlow(playlist.id)
                        .first()
                        .map { it.id }
                        .filterNot(LocalMediaIds::isLocal)
                val moved = account.create(playlist.name, playlist.description, music, videoIds) != null
                if (moved) repository.deletePlaylist(playlist.id)
                onDone(moved)
            }
        }

        /** Deletes the account's own playlist on YouTube, or takes one it saved out of its library. */
        fun removeFromAccount(
            playlistId: String,
            own: Boolean,
        ) {
            val account = accountEdits ?: return
            viewModelScope.launch { if (own) account.delete(playlistId) else account.setInLibrary(playlistId, saved = false) }
        }

        fun renameOnAccount(
            playlistId: String,
            name: String,
        ) {
            val account = accountEdits ?: return
            viewModelScope.launch { account.edit(playlistId, name, description = null) }
        }

        fun deletePlaylist(playlistId: String) {
            viewModelScope.launch {
                repository.deletePlaylist(playlistId)
            }
        }
    }

data class PlaylistsUiState(
    val isLoading: Boolean = false,
    val playlists: List<PlaylistInfo> = emptyList(),
    val savedPlaylists: List<PlaylistInfo> = emptyList(),
)
