package io.github.aedev.flow.data.account

import androidx.annotation.StringRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The account's YouTube playlists for one video in a Save sheet, listed with Flow's own, and saving the video to them.
 * Empty without an account, so the sheet shows only Flow's playlists.
 */
class AccountSaveChoices(
    private val account: AccountPlaylists?,
    private val scope: CoroutineScope,
    private val music: Boolean = false,
) {
    private val _choices = MutableStateFlow<List<AccountPlaylistChoice>>(emptyList())
    val choices: StateFlow<List<AccountPlaylistChoice>> = _choices.asStateFlow()

    private var loadedFor: String? = null

    fun load(videoId: String) {
        val account = account ?: return
        if (loadedFor == videoId) return
        loadedFor = videoId
        _choices.value = emptyList()
        scope.launch { _choices.value = account.choicesFor(videoId, music)?.getOrNull().orEmpty() }
    }

    /** Whether new playlists are made on the account rather than in Flow. */
    val createsOnAccount: Boolean get() = account != null

    /** Makes a playlist on the account holding [videoIds], listed at once; false when there is no account or YouTube refused. */
    suspend fun create(
        title: String,
        description: String,
        videoIds: List<String>,
    ): Boolean {
        val account = account ?: return false
        val id = account.create(title, description, music, videoIds) ?: return false
        _choices.update { choices ->
            listOf(AccountPlaylistChoice(id, title, PlaylistPrivacy.PRIVATE, containsVideo = true)) + choices.filterNot { it.id == id }
        }
        return true
    }

    fun has(playlistId: String): Boolean = _choices.value.any { it.id == playlistId }

    fun isSaved(playlistId: String): Boolean = _choices.value.any { it.id == playlistId && it.containsVideo }

    @StringRes
    fun privacyLabel(privacy: PlaylistPrivacy): Int? = account?.privacyLabel(privacy)

    /** Saves [videoId] to [playlistId] on YouTube or takes it out, showing it at once and undoing it if YouTube refused. */
    fun set(
        videoId: String,
        playlistId: String,
        saved: Boolean,
    ) {
        val account = account ?: return
        mark(playlistId, saved)
        scope.launch { if (!account.setSaved(playlistId, videoId, saved)) mark(playlistId, !saved) }
    }

    private fun mark(
        playlistId: String,
        saved: Boolean,
    ) = _choices.update { choices -> choices.map { if (it.id == playlistId) it.copy(containsVideo = saved) else it } }

    companion object {
        /** YouTube's id for the account's Watch later, which Flow shows as its own Watch later. */
        const val WATCH_LATER_ID = "WL"
    }
}
