package io.github.aedev.flow.data.account

import androidx.annotation.StringRes
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.time.LocalDate

/** One of the account's lists on YouTube that Flow shows inside its own list of the same name. */
enum class AccountList {
    WATCH_LATER,
    LIKED_VIDEOS,
    LIKED_MUSIC,
    HISTORY,

    /** Songs played in YouTube Music, which keeps a history of its own; read when History opens. */
    MUSIC_HISTORY,
    SAVED_SHORTS,

    /** Songs added to the account's YouTube Music library, apart from its likes. */
    LIBRARY_SONGS,
}

/** The music collection id Flow opens the account's [AccountList.LIBRARY_SONGS] under. */
const val ACCOUNT_LIBRARY_SONGS_ID = "FEmusic_liked_videos"

/** One of the account's YouTube playlists, as Flow's playlist screens list it. */
data class AccountLibraryPlaylist(
    val playlist: PlaylistInfo,
    /** Made by the account, rather than saved from another channel. */
    val isOwn: Boolean,
)

/** One of the account's lists as read so far. */
data class AccountListRead(
    val videos: List<Video> = emptyList(),
    /** YouTube's own count, unavailable videos included; null when it does not give one. */
    val total: Int? = null,
    val hasMore: Boolean = false,
    /** History only: the day YouTube lists each video under, by video id, where it named one. */
    val days: Map<String, LocalDate> = emptyMap(),
    /** Flow's own list already holds all of this one, the part not read yet too. */
    val heldByFlow: Boolean = false,
    /** History only: how far into each video the account is, in milliseconds, where YouTube says. */
    val positions: Map<String, Long> = emptyMap(),
    /** Watch later and Saved Shorts only: when Flow first saw a video there that an earlier read did not have. */
    val seenAt: Map<String, Long> = emptyMap(),
)

/**
 * The signed-in account's YouTube library, shown inside Flow's own library screens. Builds without sign-in bind none,
 * and while nobody is signed in every flow is empty, so the screens show only Flow's own library.
 */
interface AccountLibrary {
    /** The name Flow shows the account's [AccountList.LIBRARY_SONGS] under. */
    @get:StringRes
    val librarySongsTitle: Int get() = 0

    /** The account's YouTube playlists, or with [music] its YouTube Music library's; read when first collected. */
    fun playlists(music: Boolean): Flow<List<AccountLibraryPlaylist>>

    /** One of the account's lists, newest first, from its first page; [loadMore] adds the next. */
    fun read(list: AccountList): Flow<AccountListRead>

    /** The videos of [read] alone. */
    fun videos(list: AccountList): Flow<List<Video>> = read(list).map { it.videos }.distinctUntilChanged()

    /** Emits when the viewer comes back to Flow with an account signed in, whose lists may have changed in YouTube's apps. */
    val returns: Flow<Unit> get() = emptyFlow()

    /** Reads the next page of [list], when there is one and none is on its way. */
    fun loadMore(list: AccountList)

    /** Reads the first page of each of [lists] again, and with [playlists] the account's playlists, returning once they are in. */
    suspend fun refresh(
        lists: Set<AccountList>,
        playlists: Boolean = false,
    ) = Unit

    /** Takes [videoIds] out of [list] on YouTube; for the liked lists that unlikes them. */
    suspend fun remove(
        list: AccountList,
        videoIds: Set<String>,
    )

    /** Takes one watch out of the account's history: a song out of YouTube Music's, anything else out of YouTube's. */
    suspend fun removeFromHistory(
        videoId: String,
        isMusic: Boolean,
    )

    /** Whether the account's YouTube history is paused; null when nobody is signed in or YouTube has not said. */
    val historyPaused: Flow<Boolean?> get() = flowOf(null)

    /** Pauses the account's YouTube history, or resumes it; false when YouTube refused. */
    suspend fun setHistoryPaused(paused: Boolean): Boolean = false

    /** Deletes the account's whole YouTube history; false when YouTube refused. */
    suspend fun clearHistory(): Boolean = false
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

/**
 * The size of a list merged with the account's, counting the [account]'s videos not read yet. YouTube's count
 * includes videos it no longer shows, so this can be a little high.
 */
fun mergedCount(
    mergedSize: Int,
    account: AccountListRead,
): Int = if (account.heldByFlow) mergedSize else mergedSize + ((account.total ?: 0) - account.videos.size).coerceAtLeast(0)

/** The account's library songs as one card for Flow's music playlist lists, named [title]; null while it has none. */
fun AccountLibrary.librarySongsCard(title: String): Flow<PlaylistInfo?> =
    read(AccountList.LIBRARY_SONGS)
        .map { read ->
            read.videos.firstOrNull()?.let { first ->
                PlaylistInfo(
                    id = ACCOUNT_LIBRARY_SONGS_ID,
                    name = title,
                    description = "",
                    videoCount = mergedCount(read.videos.size, read),
                    thumbnailUrl = first.thumbnailUrl,
                    isPrivate = false,
                    createdAt = 0L,
                )
            }
        }.distinctUntilChanged()
