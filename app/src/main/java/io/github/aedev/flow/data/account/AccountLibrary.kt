package io.github.aedev.flow.data.account

import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.flow.Flow

/** One of the account's lists on YouTube that Flow shows inside its own list of the same name. */
enum class AccountList {
    WATCH_LATER,
    LIKED_VIDEOS,
    LIKED_MUSIC,
    HISTORY,
}

/** One of the account's YouTube playlists, as Flow's playlist screens list it. */
data class AccountLibraryPlaylist(
    val playlist: PlaylistInfo,
    /** Made by the account, rather than saved from another channel. */
    val isOwn: Boolean,
)

/**
 * The signed-in account's YouTube library, shown inside Flow's own library screens. Builds without sign-in bind none,
 * and while nobody is signed in every flow is empty, so the screens show only Flow's own library.
 */
interface AccountLibrary {
    /** The account's YouTube playlists, or with [music] its YouTube Music library's; read when first collected. */
    fun playlists(music: Boolean): Flow<List<AccountLibraryPlaylist>>

    /** The videos in one of the account's lists, newest first. */
    fun videos(list: AccountList): Flow<List<Video>>

    /** Takes [videoIds] out of [list] on YouTube; for the liked lists that unlikes them. */
    suspend fun remove(
        list: AccountList,
        videoIds: Set<String>,
    )
}

/** Flow's own items, then the account's that Flow does not already have, in the account's order. */
fun <T> List<T>.withAccountItems(
    account: List<T>,
    id: (T) -> String,
): List<T> {
    if (account.isEmpty()) return this
    val own = mapTo(HashSet(), id)
    return this + account.filterNot { id(it) in own }
}
