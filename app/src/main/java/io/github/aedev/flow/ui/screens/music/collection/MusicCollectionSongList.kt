package io.github.aedev.flow.ui.screens.music.collection

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PlaylistDetails
import io.github.aedev.flow.innertube.pages.PlaylistSongEntry
import io.github.aedev.flow.utils.ThumbnailUrlResolver

/** The names of every song in a long playlist, asked for when a search opens before all its pages are in. */
sealed interface SongList {
    data object NotAsked : SongList

    data object Loading : SongList

    /** Search falls back to loading the playlist page by page. */
    data object Unavailable : SongList

    data class Ready(
        val tracks: List<MusicTrack>,
    ) : SongList

    /** Without songs just taken out of the playlist, which a search would otherwise still find. */
    fun without(videoIds: Set<String>): SongList = if (this is Ready) Ready(tracks.filterNot { it.videoId in videoIds }) else this
}

/** Liked music's list once the likes changed: without the [unliked] songs, and dropped once no account has more to read. */
internal fun SongList.afterLikes(
    unliked: Set<String>,
    details: PlaylistDetails,
): SongList = if (details.continuation == null) SongList.NotAsked else without(unliked)

internal fun PlaylistSongEntry.toMusicTrack(): MusicTrack =
    MusicTrack(
        videoId = videoId,
        title = title,
        artist = artists.joinToString(", "),
        thumbnailUrl = ThumbnailUrlResolver.buildHighQualityYoutubeThumbnail(videoId),
        duration = 0,
        album = album.orEmpty(),
        artists = artists.map { MusicArtist(it) },
    )

/** The whole playlist in its order: the loaded songs with all their details, the rest by name only. */
internal fun wholePlaylist(
    loaded: List<MusicTrack>,
    all: List<MusicTrack>,
): List<MusicTrack> {
    val loadedIds = loaded.mapTo(HashSet()) { it.videoId }
    return loaded + all.filterNot { it.videoId in loadedIds }.distinctBy { it.videoId }
}

/** The songs a page works with: while [searching] a playlist that is not all loaded, every song it has. */
@Composable
internal fun rememberCollectionTracks(
    loaded: List<MusicTrack>,
    songList: SongList,
    searching: Boolean,
    hasMore: Boolean,
    showId: String?,
    onNeedSongList: () -> Unit,
): List<MusicTrack> {
    LaunchedEffect(searching, hasMore) { if (searching && hasMore) onNeedSongList() }
    val all = (songList as? SongList.Ready)?.tracks
    return remember(loaded, all, searching, showId) {
        val songs = if (searching && all != null) wholePlaylist(loaded, all) else loaded
        if (showId != null) songs.asEpisodesOf(showId) else songs
    }
}
