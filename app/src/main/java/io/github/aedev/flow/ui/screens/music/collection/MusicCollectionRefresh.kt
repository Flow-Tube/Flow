package io.github.aedev.flow.ui.screens.music.collection

import android.util.Log
import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.music.model.PlaylistDetails
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "MusicCollectionRefresh"
internal const val REMOTE_TIMEOUT_MS = 12_000L

/** The first page of [collectionId] on YouTube Music; null when it could not be read. */
internal suspend fun fetchCollection(collectionId: String): PlaylistDetails? =
    runCatching { withTimeoutOrNull(REMOTE_TIMEOUT_MS) { YouTubeMusicService.fetchPlaylistDetails(collectionId) } }
        .onFailure { Log.w(TAG, "Remote load failed for $collectionId", it) }
        .getOrNull()

/** Reads the account's own playlist again each time the viewer comes back to Flow, once its page is on screen. */
internal suspend fun MutableStateFlow<MusicCollectionUiState>.refreshOnReturn(
    account: AccountLibrary,
    collectionId: String,
) = account.returns.collectLatest {
    subscriptionCount.first { it > 0 }
    refreshOwn(collectionId)
}

/** Shows what changed on YouTube in the account's own playlist since it was read, as far as it had been scrolled. */
internal suspend fun MutableStateFlow<MusicCollectionUiState>.refreshOwn(collectionId: String) {
    val shown = value.details?.takeIf { value.isAccountOwn && !value.isLoadingMore } ?: return
    val fresh = fetchCollection(collectionId)?.takeUnless { it.sameStartAs(shown) }?.withPagesUpTo(shown.tracks.size) ?: return
    update { state ->
        if (state.details !== shown) return@update state
        val count = maxOf(fresh.trackCount, fresh.totalTrackCount ?: 0)
        state.copy(details = fresh.copy(trackCount = count), songList = SongList.NotAsked)
    }
}

/** Whether [shown] is still what this first page says: its name, its first songs and, for a whole list, its length. */
internal fun PlaylistDetails.sameStartAs(shown: PlaylistDetails): Boolean {
    val ids = tracks.map { it.videoId }
    return title == shown.title &&
        shown.tracks.take(ids.size).map { it.videoId } == ids &&
        (continuation != null || shown.tracks.size == ids.size)
}

/** This playlist with pages read until it holds [count] songs or ends; null when a page failed. */
private suspend fun PlaylistDetails.withPagesUpTo(count: Int): PlaylistDetails? {
    var details = this
    while (details.tracks.size < count) {
        val token = details.continuation ?: break
        val (tracks, next) = YouTubeMusicService.fetchPlaylistContinuation(details.id, token) ?: return null
        details = details.appending(tracks, next)
        if (tracks.isEmpty()) break
    }
    return details
}
