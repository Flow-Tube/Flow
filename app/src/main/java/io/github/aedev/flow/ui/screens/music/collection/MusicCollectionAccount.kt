package io.github.aedev.flow.ui.screens.music.collection

import io.github.aedev.flow.R
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A YouTube Music playlist or album as the signed-in account has it: one it made is changed on YouTube from its page,
 * and one it keeps is saved to its library or taken out. Each change shows at once and is undone, with a message, if
 * YouTube refuses it. Without an account each call returns false, for the page to change Flow's own.
 */
internal class MusicCollectionAccount(
    private val account: AccountPlaylists?,
    private val collectionId: String,
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<MusicCollectionUiState>,
    private val tell: suspend (CollectionMessage) -> Unit,
) {
    private val playlistId: String get() = collectionId.removePrefix("VL")

    /** Reads whether the account made this playlist, or else whether its library has it. */
    fun check() {
        val account = account ?: return
        scope.launch {
            if (account.owns(playlistId)) {
                state.update { it.copy(isAccountOwn = true) }
                val privacy = account.privacyOf(playlistId)
                state.update { it.copy(accountPrivacy = privacy) }
            } else {
                account.isInLibrary(playlistId)?.let { kept -> state.update { it.copy(inAccountLibrary = kept) } }
            }
        }
    }

    private fun own(): AccountPlaylists? = account?.takeIf { state.value.isAccountOwn }

    fun remove(videoIds: Set<String>): Boolean {
        val account = own() ?: return false
        val before = state.value
        state.update {
            it.copy(
                details = it.details?.let { d -> d.copy(tracks = d.tracks.filterNot { t -> t.videoId in videoIds }) },
                songList = it.songList.without(videoIds),
            )
        }
        launchOrUndo({ state.update { it.copy(details = before.details, songList = before.songList) } }) {
            account.remove(playlistId, videoIds)
        }
        return true
    }

    fun reorder(order: List<String>): Boolean {
        val account = own() ?: return false
        val before = state.value.details
        val position = order.withIndex().associate { (index, id) -> id to index }
        state.update {
            it.copy(
                details =
                    it.details?.let { d ->
                        d.copy(
                            tracks =
                                d.tracks.sortedBy { t ->
                                    position[t.videoId]
                                        ?: Int.MAX_VALUE
                                },
                        )
                    },
            )
        }
        launchOrUndo({ state.update { it.copy(details = before) } }) { account.reorder(playlistId, order) }
        return true
    }

    fun edit(
        name: String,
        description: String,
        privacy: PlaylistPrivacy?,
    ): Boolean {
        val account = own() ?: return false
        val before = state.value
        state.update {
            it.copy(
                details = it.details?.copy(title = name, description = description),
                accountPrivacy =
                    privacy ?: it.accountPrivacy,
            )
        }
        launchOrUndo({ state.update { it.copy(details = before.details, accountPrivacy = before.accountPrivacy) } }) {
            account.edit(playlistId, name, description, privacy.takeIf { it != before.accountPrivacy })
        }
        return true
    }

    fun add(track: MusicTrack): Boolean {
        val account = own() ?: return false
        val before = state.value.details
        state.update { it.copy(details = it.details?.let { d -> d.copy(tracks = d.tracks + track, trackCount = d.trackCount + 1) }) }
        launchOrUndo({ state.update { it.copy(details = before) } }) { account.setSaved(playlistId, track.videoId, saved = true) }
        return true
    }

    /** Deletes the playlist on YouTube; the page closes at once, and a refusal is told wherever the viewer is. */
    fun delete(): Boolean {
        val account = own() ?: return false
        state.update { it.copy(isDeleted = true) }
        scope.launch {
            withContext(NonCancellable) {
                if (!account.delete(playlistId)) tell(CollectionMessage(stringRes = R.string.auth_playlist_change_refused))
            }
        }
        return true
    }

    /** Saves the album or playlist to the account's library, or takes it out, alongside Flow's own copy. */
    fun setInLibrary(saved: Boolean) {
        val account = account ?: return
        if (state.value.inAccountLibrary == null) return
        val id = state.value.details?.audioPlaylistId ?: playlistId
        state.update { it.copy(inAccountLibrary = saved) }
        launchOrUndo({ state.update { it.copy(inAccountLibrary = !saved) } }) { account.setInLibrary(id, saved) }
    }

    /** Makes a playlist on the account holding [tracks]: what to tell, or null without an account or when YouTube refused. */
    suspend fun copyToNew(
        name: String,
        description: String,
        tracks: List<MusicTrack>,
    ): CollectionMessage? {
        val account = account ?: return null
        val videoIds = tracks.map { it.videoId }.filterNot(LocalMediaIds::isLocal)
        account.create(name, description, music = true, videoIds = videoIds) ?: return null
        return CollectionMessage(pluralRes = R.plurals.merge_playlist_success, count = videoIds.size, args = listOf(videoIds.size, name))
    }

    private fun launchOrUndo(
        undo: () -> Unit,
        send: suspend () -> Boolean,
    ) {
        scope.launch {
            if (!send()) {
                undo()
                tell(CollectionMessage(stringRes = R.string.auth_playlist_change_refused))
            }
        }
    }
}
