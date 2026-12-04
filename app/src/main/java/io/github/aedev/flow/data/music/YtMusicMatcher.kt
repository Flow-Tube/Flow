package io.github.aedev.flow.data.music

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.data.scrobble.matchKey
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import javax.inject.Inject
import javax.inject.Singleton

/** Finds the YouTube Music track for a song known only by artist and title, as Last.fm or Shazam name it. */
@Singleton
class YtMusicMatcher
    @Inject
    constructor() {
        /**
         * Searches songs first and, when [includeVideos], music videos next. With [requireTitle] off the
         * first song by the artist is accepted when no title matches.
         */
        suspend fun find(
            artist: String,
            title: String,
            requireTitle: Boolean = true,
            includeVideos: Boolean = false,
        ): MusicTrack? {
            val filters = listOfNotNull(YouTube.SearchFilter.FILTER_SONG, YouTube.SearchFilter.FILTER_VIDEO.takeIf { includeVideos })
            for (filter in filters) {
                val songs =
                    YouTube
                        .search("$artist $title", filter)
                        .getOrNull()
                        ?.items
                        ?.filterIsInstance<SongItem>()
                        .orEmpty()
                pickSong(songs, artist, title, requireTitle)?.let { return InnertubeMusicService.convertToMusicTrack(it) }
            }
            return null
        }
    }

/** The first result by [artist] whose title matches [title], else (unless [requireTitle]) the first by [artist]. */
internal fun pickSong(
    songs: List<SongItem>,
    artist: String,
    title: String,
    requireTitle: Boolean,
): SongItem? {
    val wantedArtist = artist.matchKey()
    val byArtist = songs.filter { song -> song.artists.any { it.name.matchKey() == wantedArtist } }
    val wantedTitle = title.titleKey()
    return byArtist.firstOrNull { it.title.titleKey() == wantedTitle } ?: byArtist.firstOrNull().takeUnless { requireTitle }
}

/** Letters and digits only, with any bracketed suffix such as "(feat. X)" or "[Live]" dropped. */
private fun String.titleKey(): String =
    replace(Regex("\\s*[(\\[].*?[)\\]]"), "")
        .matchKey()
        .filter { it.isLetterOrDigit() }
