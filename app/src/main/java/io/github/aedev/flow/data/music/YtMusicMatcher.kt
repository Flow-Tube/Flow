package io.github.aedev.flow.data.music

import io.github.aedev.flow.data.music.match.SongMatching
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.data.scrobble.matchKey
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.SongItem
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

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

        /**
         * The YouTube Music recording of a song another catalogue lists, as a playlist import needs it: the
         * artist has to be credited, the version has to agree, and the length has to be within
         * [RECORDING_LENGTH_TOLERANCE_SECONDS] whenever both sides know it. A music video is taken only with
         * an exact title and a known, agreeing length. A failed search is a failure, not a miss, so the
         * caller can tell an outage from songs YouTube Music doesn't have.
         */
        suspend fun findRecording(
            title: String,
            artists: List<String>,
            album: String?,
            durationSeconds: Int,
        ): Result<MusicTrack?> {
            val request = SongMatching.Song(title, artists.joinToString(", "), durationSeconds)
            val query = listOf(title, artists.firstOrNull().orEmpty()).map(String::trim).filter(String::isNotEmpty).joinToString(" ")
            if (title.isBlank()) return Result.success(null)
            var failure: Throwable? = null
            for (videos in listOf(false, true)) {
                val filter = if (videos) YouTube.SearchFilter.FILTER_VIDEO else YouTube.SearchFilter.FILTER_SONG
                val result = YouTube.search(query, filter)
                val page = result.getOrNull()
                if (page == null) {
                    if (failure == null) failure = result.exceptionOrNull()
                    continue
                }
                val match = pickRecording(page.items.filterIsInstance<SongItem>(), request, album, videos)
                if (match != null) return Result.success(InnertubeMusicService.convertToMusicTrack(match))
            }
            return failure?.let { Result.failure(it) } ?: Result.success(null)
        }
    }

/** Seconds a matched recording may differ from the listed one before it counts as another cut. */
internal const val RECORDING_LENGTH_TOLERANCE_SECONDS = 3

/**
 * The best of [items] for [request], ranked by [SongMatching] with a same-[album] result preferred. With
 * [videos], only an exact title with a known length counts, since a video's title often carries more.
 */
internal fun pickRecording(
    items: List<SongItem>,
    request: SongMatching.Song,
    album: String?,
    videos: Boolean,
): SongItem? =
    SongMatching
        .ranked(
            candidates = items,
            request = request,
            describe = { item -> SongMatching.Song(item.title, item.artists.joinToString(", ") { it.name }, item.duration ?: 0) },
            preferred = { item -> !album.isNullOrBlank() && item.album?.name.equals(album, ignoreCase = true) },
        ).firstOrNull { item ->
            val length = item.duration ?: 0
            val bothKnown = length > 0 && request.durationSeconds > 0
            val lengthAgrees = !bothKnown || abs(length - request.durationSeconds) <= RECORDING_LENGTH_TOLERANCE_SECONDS
            lengthAgrees && (!videos || (bothKnown && SongMatching.sameTitle(item.title, request.title)))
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
