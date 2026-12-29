package io.github.aedev.flow.ui.screens.playlists

import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A YouTube playlist the signed-in account made, changed on YouTube from its page: each change shows at once and is
 * undone, with a message, if YouTube refuses it. Without an account no playlist is the account's, and each call
 * returns false for the page to change Flow's own.
 */
internal class PlaylistAccountEdits(
    private val account: AccountPlaylists?,
    private val playlistId: String,
    private val scope: CoroutineScope,
    private val uiState: MutableStateFlow<PlaylistDetailUiState>,
    private val showList: (transform: (List<Video>) -> List<Video>) -> Unit,
    private val tell: suspend (PlaylistUiMessage) -> Unit,
) {
    private val isOwn: Boolean get() = account != null && uiState.value.isAccountOwn

    /** Marks the playlist as the account's once YouTube lists it among the account's own. */
    fun check() {
        val account = account ?: return
        scope.launch {
            if (!account.owns(playlistId)) return@launch
            uiState.update { it.copy(isAccountOwn = true) }
            val privacy = account.privacyOf(playlistId)
            uiState.update { it.copy(accountPrivacy = privacy) }
        }
    }

    fun remove(videoIds: Set<String>): Boolean {
        val account = account?.takeIf { isOwn } ?: return false
        val before = uiState.value.videos
        showList { videos -> videos.filterNot { it.id in videoIds } }
        uiState.update { state -> state.copy(videoCount = state.videoCount?.minus(videoIds.size)?.coerceAtLeast(0)) }
        scope.launch {
            if (account.remove(playlistId, videoIds)) {
                tell(PlaylistUiMessage(pluralRes = R.plurals.playlist_videos_removed, count = videoIds.size, args = listOf(videoIds.size)))
            } else {
                showList { before }
                uiState.update { state -> state.copy(videoCount = state.videoCount?.plus(videoIds.size)) }
                tell(PlaylistUiMessage(stringRes = R.string.auth_playlist_change_refused))
            }
        }
        return true
    }

    fun reorder(order: List<String>): Boolean {
        val account = account?.takeIf { isOwn } ?: return false
        val before = uiState.value.videos
        val position = order.withIndex().associate { (index, id) -> id to index }
        showList { videos -> videos.sortedBy { position[it.id] ?: Int.MAX_VALUE } }
        scope.launch {
            if (!account.reorder(playlistId, order)) {
                showList { before }
                tell(PlaylistUiMessage(stringRes = R.string.auth_playlist_change_refused))
            }
        }
        return true
    }

    fun edit(
        name: String,
        description: String,
        privacy: PlaylistPrivacy?,
    ): Boolean {
        val account = account?.takeIf { isOwn } ?: return false
        val before = uiState.value
        uiState.update { it.copy(playlistName = name, description = description, accountPrivacy = privacy ?: it.accountPrivacy) }
        scope.launch {
            if (!account.edit(playlistId, name, description, privacy.takeIf { it != before.accountPrivacy })) {
                uiState.update {
                    it.copy(playlistName = before.playlistName, description = before.description, accountPrivacy = before.accountPrivacy)
                }
                tell(PlaylistUiMessage(stringRes = R.string.auth_playlist_change_refused))
            }
        }
        return true
    }

    /** Deletes the playlist on YouTube; the page closes at once, and a refusal is told wherever the viewer is. */
    fun delete(): Boolean {
        val account = account?.takeIf { isOwn } ?: return false
        scope.launch {
            withContext(NonCancellable) {
                if (!account.delete(playlistId)) tell(PlaylistUiMessage(stringRes = R.string.auth_playlist_change_refused))
            }
        }
        return true
    }

    /** Makes a playlist on the account holding [videos]: what to tell, or null without an account or when YouTube refused. */
    suspend fun copyToNew(
        name: String,
        description: String,
        videos: List<Video>,
    ): PlaylistUiMessage? {
        val account = account ?: return null
        val videoIds = videos.map { it.id }.filterNot(LocalMediaIds::isLocal)
        account.create(name, description, music = false, videoIds = videoIds) ?: return null
        return PlaylistUiMessage(pluralRes = R.plurals.merge_playlist_success, count = videoIds.size, args = listOf(videoIds.size, name))
    }
}
