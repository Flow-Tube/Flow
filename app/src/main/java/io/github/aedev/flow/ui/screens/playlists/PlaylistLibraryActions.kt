package io.github.aedev.flow.ui.screens.playlists

import android.util.Log
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

private const val TAG = "PlaylistLibrary"

/**
 * What a playlist page does with the library: save the playlist, take it out, move it between the
 * video and music libraries, or copy its videos to another. [loadedState] waits for the whole list.
 */
internal class PlaylistLibraryActions(
    private val playlistId: String,
    private val repository: PlaylistRepository,
    private val uiState: MutableStateFlow<PlaylistDetailUiState>,
    private val loadedState: suspend () -> PlaylistDetailUiState,
    private val send: suspend (PlaylistUiMessage) -> Unit,
    private val copyToAccount: suspend (name: String, description: String, videos: List<Video>) -> PlaylistUiMessage? = { _, _, _ -> null },
) {
    suspend fun save() {
        val state = loadedState()
        try {
            repository.saveExternalPlaylist(
                id = playlistId,
                name = state.playlistName,
                description = state.description,
                thumbnailUrl = state.thumbnailUrl,
                isMusic = state.isFromMusic,
                videos = state.videos,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Saving $playlistId failed", e)
            send(PlaylistUiMessage(stringRes = R.string.toast_failed_to_save_playlist))
            return
        }
        uiState.update { it.copy(isLocalPlaylist = true, isSaved = true, isInMusicLibrary = state.isFromMusic) }
        val saved = if (state.isFromMusic) R.string.toast_saved_playlist_to_music_library else R.string.ui_playlist_saved_to_library
        send(PlaylistUiMessage(stringRes = saved))
    }

    suspend fun moveToOther() {
        val toMusic = uiState.value.isInMusicLibrary?.not() ?: return
        repository.moveToLibrary(playlistId, isMusic = toMusic)
        uiState.update { it.copy(isInMusicLibrary = toMusic) }
        send(PlaylistUiMessage(stringRes = if (toMusic) R.string.playlist_moved_to_music else R.string.playlist_moved_to_videos))
    }

    suspend fun unsave() {
        repository.unsaveExternalPlaylist(playlistId)
        uiState.update { it.copy(isLocalPlaylist = false, isSaved = false, isInMusicLibrary = null) }
        send(PlaylistUiMessage(stringRes = R.string.ui_playlist_removed_from_library))
    }

    suspend fun mergeInto(targetPlaylistId: String) = send(mergeVideosIntoPlaylist(repository, loadedState().videos, targetPlaylistId))

    suspend fun createAndMerge(
        name: String,
        description: String,
    ) {
        val videos = loadedState().videos
        send(copyToAccount(name, description, videos) ?: createVideoPlaylistAndMerge(repository, videos, name, description))
    }
}
