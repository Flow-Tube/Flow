package io.github.aedev.flow.ui.screens.playlists

import io.github.aedev.flow.data.account.AccountLibrary
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountListRead
import io.github.aedev.flow.data.account.mergedCount
import io.github.aedev.flow.data.account.withAccountItems
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/**
 * The account's Watch later or Liked videos that Flow's own list shows after its items, paged as the list scrolls, and
 * taken out on YouTube when removed. Without an account the list is Flow's alone.
 */
internal class PlaylistAccountItems(
    private val account: AccountLibrary?,
    private val scope: CoroutineScope,
) {
    class Merged(
        val videos: List<Video>,
        val hasMore: Boolean,
        /** The whole list's size, null while it is just [videos]. */
        val videoCount: Int?,
    )

    private var list: AccountList? = null

    /** Ids shown from the account's own list on YouTube, which only YouTube can take them out of. */
    private var accountOnlyIds: Set<String> = emptySet()

    /** Each value of [own] with the account's [list] after its videos, again whenever either changes. */
    fun <T> merged(
        list: AccountList,
        own: Flow<T>,
        videosOf: (T) -> List<Video>,
    ): Flow<Pair<T, Merged>> {
        this.list = list
        val read = account?.read(list) ?: flowOf(AccountListRead())
        return combine(own, read) { value, onAccount ->
            val ownVideos = videosOf(value)
            val shown = ownVideos.withAccountItems(onAccount.videos, Video::id)
            accountOnlyIds = shown.drop(ownVideos.size).mapTo(HashSet(), Video::id)
            value to Merged(shown, onAccount.hasMore, onAccount.total?.let { mergedCount(shown.size, onAccount) })
        }
    }

    /** Pages the account's list; false when this screen merges none, so the caller pages its own. */
    fun loadMore(): Boolean {
        val list = list ?: return false
        account?.loadMore(list)
        return true
    }

    /** Takes the account's videos among [videoIds] out of its list on YouTube. */
    fun removeFromAccount(videoIds: Set<String>) {
        val list = list ?: return
        val onAccount = videoIds intersect accountOnlyIds
        if (onAccount.isNotEmpty()) scope.launch { account?.remove(list, onAccount) }
    }
}

/** The list as [merged] shows it, Flow's videos first, with the account's count when it gave one. */
internal fun PlaylistDetailUiState.showing(merged: PlaylistAccountItems.Merged): PlaylistDetailUiState =
    copy(
        videos = merged.videos,
        thumbnailUrl =
            merged.videos
                .firstOrNull()
                ?.thumbnailUrl
                .orEmpty(),
        hasMorePages = merged.hasMore,
        videoCount = merged.videoCount,
    )
