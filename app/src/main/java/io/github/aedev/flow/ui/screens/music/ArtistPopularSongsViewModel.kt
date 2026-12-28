package io.github.aedev.flow.ui.screens.music

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.music.model.ArtistDetails
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import io.github.aedev.flow.utils.PerformanceDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** An artist's longer list of popular songs, asked for once per artist after the page is on screen. */
@HiltViewModel
class ArtistPopularSongsViewModel
    @Inject
    constructor() : ViewModel() {
        private val _songs = MutableStateFlow<List<SongItem>>(emptyList())
        val songs: StateFlow<List<SongItem>> = _songs.asStateFlow()
        private var requested: String? = null

        fun load(artist: ArtistDetails) {
            if (artist.topTracks.isEmpty() || requested == artist.channelId) return
            requested = artist.channelId
            _songs.value = emptyList()
            viewModelScope.launch(PerformanceDispatcher.networkIO) {
                val known = artist.topTracks.mapTo(HashSet()) { it.videoId }
                val songs = YouTube.artistPopularSongs(artist.channelId, known).getOrNull().orEmpty()
                if (requested == artist.channelId) _songs.value = songs
            }
        }
    }

/**
 * The artist with [popular] for its top songs. A song the page already had keeps its own row, which
 * knows its album and artists; without a list that shares a song with the page, nothing changes.
 */
internal fun ArtistDetails.withPopularSongs(popular: List<SongItem>): ArtistDetails {
    val known = topTracks.associateBy { it.videoId }
    if (popular.none { it.id in known }) return this
    val listed = popular.map { song -> known[song.id] ?: song.toArtistTrack(this) }
    val listedIds = listed.mapTo(HashSet()) { it.videoId }
    return copy(topTracks = listed + topTracks.filterNot { it.videoId in listedIds })
}

private fun SongItem.toArtistTrack(artist: ArtistDetails): MusicTrack {
    val track = convertSongToMusicTrack(this)
    val soloArtist = track.artist == artist.name
    return track.copy(
        album = "",
        channelId = artist.channelId,
        artists = if (soloArtist) listOf(MusicArtist(artist.name, artist.channelId)) else track.artists,
    )
}
