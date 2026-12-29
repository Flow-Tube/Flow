package io.github.aedev.flow.auth.library

import io.github.aedev.flow.data.account.AccountLibraryPlaylist

/** Both of [account]'s playlist lists, as read: YouTube's and YouTube Music's library. */
internal class PlaylistLists(
    val account: String,
    val youtube: List<AccountLibraryPlaylist>,
    val youtubeMusic: List<AccountLibraryPlaylist>,
) {
    /** The ids of the playlists the account made. */
    fun ownIds(): Set<String> = (youtube + youtubeMusic).filter { it.isOwn }.mapTo(HashSet()) { it.playlist.id }
}

/** The account's playlists as Flow's Library shows them: each under Music or under Videos, never both. */
internal data class AccountPlaylistSplit(
    val music: List<AccountLibraryPlaylist> = emptyList(),
    val videos: List<AccountLibraryPlaylist> = emptyList(),
) {
    private val musicIds = music.mapTo(HashSet()) { it.playlist.id }
    private val videoIds = videos.mapTo(HashSet()) { it.playlist.id }

    /** True when [playlistId] is listed under Music, false under Videos, null when it is in neither. */
    fun isMusic(playlistId: String): Boolean? =
        when (playlistId) {
            in musicIds -> true
            in videoIds -> false
            else -> null
        }
}

/**
 * Splits the account's playlists the way the official apps show them. YouTube lists every playlist ([youtube]), while
 * YouTube Music's library ([youtubeMusic]) lists those made or saved there or holding music, so a playlist in YouTube
 * Music's list goes under Music and every other under Videos. A playlist Flow made keeps the kind it was made as
 * ([madeAs], true for music), even before either list shows it. YouTube Music lists every empty playlist and nothing
 * says which app made one, so an empty playlist of the account's own stays on the side it showed on while it held
 * something ([shownAs], see [playlistSidesShown]), and one never seen holding anything goes under Videos.
 */
internal fun splitAccountPlaylists(
    youtube: List<AccountLibraryPlaylist>,
    youtubeMusic: List<AccountLibraryPlaylist>,
    madeAs: Map<String, Boolean>,
    shownAs: Map<String, Boolean> = emptyMap(),
): AccountPlaylistSplit {
    val onYouTube = youtube.associateBy { it.playlist.id }
    val inMusicLibrary = youtubeMusic.mapTo(HashSet()) { it.playlist.id }

    fun isMusic(playlist: AccountLibraryPlaylist): Boolean {
        val id = playlist.playlist.id
        madeAs[id]?.let { return it }
        val listed = onYouTube[id]
        if (listed != null && listed.isEmptyOwn()) return shownAs[id] ?: false
        return id in inMusicLibrary
    }
    val musicOnly = youtubeMusic.filter { it.playlist.id !in onYouTube }
    val youtubeOnly = youtube.filter { it.playlist.id !in inMusicLibrary }
    // YouTube's own-or-saved flag is the one checked on the phone, so it wins over YouTube Music's guess.
    val music = (youtubeMusic + youtubeOnly).filter(::isMusic).map { it.copy(isOwn = onYouTube[it.playlist.id]?.isOwn ?: it.isOwn) }
    val videos = (youtube + musicOnly).filterNot(::isMusic)
    return AccountPlaylistSplit(music.distinctBy { it.playlist.id }, videos.distinctBy { it.playlist.id })
}

/** The side each of the account's own playlists that holds something shows on now: true for Music. */
internal fun playlistSidesShown(
    youtube: List<AccountLibraryPlaylist>,
    youtubeMusic: List<AccountLibraryPlaylist>,
): Map<String, Boolean> {
    val inMusicLibrary = youtubeMusic.mapTo(HashSet()) { it.playlist.id }
    return youtube.filter { it.isOwn && !it.isEmptyOwn() }.associate { it.playlist.id to (it.playlist.id in inMusicLibrary) }
}

private fun AccountLibraryPlaylist.isEmptyOwn(): Boolean = isOwn && playlist.videoCount == 0
