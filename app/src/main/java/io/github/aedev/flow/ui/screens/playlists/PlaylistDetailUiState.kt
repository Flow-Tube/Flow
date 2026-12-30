package io.github.aedev.flow.ui.screens.playlists

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.ui.components.shared.quickactions.QuickActionUndo

data class PlaylistUiMessage(
    @param:StringRes val stringRes: Int = 0,
    @param:PluralsRes val pluralRes: Int = 0,
    val count: Int = 0,
    val args: List<Any> = emptyList(),
    val undo: QuickActionUndo? = null,
)

data class PlaylistDetailUiState(
    val playlistName: String = "",
    val ownerName: String? = null,
    val description: String = "",
    val isPrivate: Boolean = false,
    val videos: List<Video> = emptyList(),
    /** About when each video only the account has was added: its rows show no date, as YouTube gives none. */
    val addedAbout: Map<String, Long> = emptyMap(),
    val thumbnailUrl: String = "",
    /** The cover you chose for your own playlist, drawn over its first video's. */
    val customCover: String? = null,
    val isLocalPlaylist: Boolean = false,
    val isSaved: Boolean = false,
    /** A YouTube playlist the signed-in account made, which Flow changes on YouTube. */
    val isAccountOwn: Boolean = false,
    /** Who can see that playlist on YouTube; null until YouTube says. */
    val accountPrivacy: PlaylistPrivacy? = null,
    val isWatchLater: Boolean = false,
    /** Liked videos: read from the likes, where removing a video unlikes it. */
    val isLikes: Boolean = false,
    val isCourse: Boolean = false,
    /** The library a stored playlist sits in, so it can move to the other; null where it can't move. */
    val isInMusicLibrary: Boolean? = null,
    /** Read through YouTube Music, so saving it puts it in the music library. */
    val isFromMusic: Boolean = false,
    val isLoading: Boolean = true,
    /** YouTube's count for the whole playlist, unavailable videos included. */
    val videoCount: Int? = null,
    /** A YouTube playlist has pages not loaded yet. */
    val hasMorePages: Boolean = false,
    /** The next page is loading. */
    val isLoadingMore: Boolean = false,
    /** Every page left is loading, for a sort, a search, a save or a download. */
    val isLoadingAll: Boolean = false,
    /** Every page arrived and YouTube's count is higher: it left out unavailable videos. */
    val hidesUnavailable: Boolean = false,
    val errorMessage: String? = null,
    /** YouTube says the playlist does not exist, so [errorMessage] is final and retrying cannot help. */
    val isGone: Boolean = false,
) {
    /** The signed-in account's lists this page shows with Flow's own. */
    val accountLists: Set<AccountList> get() =
        when {
            isWatchLater -> setOf(AccountList.WATCH_LATER)
            isLikes -> setOf(AccountList.LIKED_VIDEOS, AccountList.LIKED_MUSIC)
            else -> emptySet()
        }
}
