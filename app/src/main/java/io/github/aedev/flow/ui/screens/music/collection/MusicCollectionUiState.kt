package io.github.aedev.flow.ui.screens.music.collection

import io.github.aedev.flow.data.account.ACCOUNT_LIBRARY_SONGS_ID
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.local.entity.PlaylistEntity
import io.github.aedev.flow.data.local.entity.coverUrl
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails

/** What kind of collection a page shows, which decides what it can do. */
enum class MusicCollectionKind {
    ALBUM,
    PLAYLIST,
    OWN,
    SAVED,
    DAILY_MIX,
    LIKED,
}

data class MusicCollectionUiState(
    val kind: MusicCollectionKind? = null,
    val details: PlaylistDetails? = null,
    /** When each song was added, for stored collections; empty for YouTube pages. */
    val addedAt: Map<String, Long> = emptyMap(),
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    val isLoadingMore: Boolean = false,
    val moreFailed: Boolean = false,
    val songList: SongList = SongList.NotAsked,
    val isSaved: Boolean = false,
    val isDeleted: Boolean = false,
    /** A podcast show, whose episodes keep their place. */
    val isPodcast: Boolean = false,
    /** Your own playlist's first-song cover, and the one you chose over it. */
    val automaticCover: String = "",
    val customCover: String? = null,
    /** A YouTube playlist the signed-in account made, which Flow changes on YouTube. */
    val isAccountOwn: Boolean = false,
    /** Who can see that playlist on YouTube; null until YouTube says. */
    val accountPrivacy: PlaylistPrivacy? = null,
    /** Whether the signed-in account keeps this album or playlist in its library; null without an account. */
    val inAccountLibrary: Boolean? = null,
) {
    /** A search that has every song's name needs no more pages, and one still asking for them waits. */
    fun loadsPages(searching: Boolean): Boolean = !isLoadingMore && !moreFailed && (!searching || songList == SongList.Unavailable)

    val isOwn: Boolean get() = kind == MusicCollectionKind.OWN

    /** The signed-in account's lists this page shows. */
    val accountLists: Set<AccountList> get() =
        when {
            kind == MusicCollectionKind.LIKED -> setOf(AccountList.LIKED_MUSIC)
            details?.id == ACCOUNT_LIBRARY_SONGS_ID -> setOf(AccountList.LIBRARY_SONGS)
            else -> emptySet()
        }

    /** Your playlist, in Flow or on the account, whose songs, name and order can change. */
    val canEdit: Boolean get() = isOwn || isAccountOwn

    /** Saved in Flow, or kept in the signed-in account's library. */
    val isKept: Boolean get() = isSaved || inAccountLibrary == true

    /** Your own playlist or Liked music, where songs can be taken out. */
    val canRemove: Boolean get() = kind == MusicCollectionKind.OWN || kind == MusicCollectionKind.LIKED

    /** Collections kept on the device share and save as a file; YouTube's own share their link. */
    val sharesAsFile: Boolean get() =
        kind == MusicCollectionKind.OWN || kind == MusicCollectionKind.LIKED ||
            kind == MusicCollectionKind.DAILY_MIX

    val canExport: Boolean get() = kind == MusicCollectionKind.OWN || kind == MusicCollectionKind.SAVED || kind == MusicCollectionKind.LIKED

    val showsSuggestions: Boolean get() = kind != null && kind != MusicCollectionKind.ALBUM && kind != MusicCollectionKind.DAILY_MIX
}

internal fun remoteKind(id: String): MusicCollectionKind =
    if (id.startsWith("MPREb_") || id.startsWith("FEmusic_library_privately_owned_release_")) {
        MusicCollectionKind.ALBUM
    } else {
        MusicCollectionKind.PLAYLIST
    }

internal fun PlaylistDetails.appending(
    more: List<MusicTrack>,
    next: String?,
): PlaylistDetails {
    val known = tracks.mapTo(HashSet()) { it.videoId }
    val added = more.filter { known.add(it.videoId) }
    return copy(tracks = tracks + added, continuation = next, trackCount = maxOf(trackCount, tracks.size + added.size))
}

internal class StoredCollection(
    val details: PlaylistDetails,
    val addedAt: Map<String, Long>,
    val automaticCover: String,
    val customCover: String?,
)

internal fun storedCollection(
    entity: PlaylistEntity,
    videos: List<Video>,
    author: String,
): StoredCollection {
    val tracks = videos.map { it.toCollectionTrack() }
    return StoredCollection(
        automaticCover = entity.thumbnailUrl.ifBlank { tracks.firstOrNull()?.thumbnailUrl.orEmpty() },
        customCover = entity.customCover,
        details =
            PlaylistDetails(
                id = entity.id,
                title = entity.name,
                thumbnailUrl = entity.coverUrl.ifBlank { tracks.firstOrNull()?.thumbnailUrl.orEmpty() },
                author = author,
                trackCount = tracks.size,
                description = entity.description.ifBlank { null },
                tracks = tracks,
            ),
        addedAt = videos.mapNotNull { video -> video.addedAtInPlaylist?.let { video.id to it } }.toMap(),
    )
}
