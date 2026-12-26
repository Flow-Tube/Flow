package io.github.aedev.flow.data.backup

import io.github.aedev.flow.data.local.SpotifyPlaylistFile
import io.github.aedev.flow.data.local.SpotifyTrack
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal const val SPOTIFY_MAX_SONGS_PER_IMPORT = 20_000
internal const val SPOTIFY_SEARCHES_AT_ONCE = 4

// Ten failed searches in a row is YouTube Music being unreachable or refusing, not ten missing songs.
internal const val SPOTIFY_FAILURES_BEFORE_STOP = 10

/**
 * How a Spotify import went. [matched] of [total] songs found a recording; [stoppedEarly] when
 * searches kept failing and the rest was never searched; [overLimit] songs past the size limits.
 */
internal data class SpotifyImportOutcome(
    val playlists: Int,
    val matched: Int,
    val total: Int,
    val misses: List<ImportMiss>,
    val stoppedEarly: Boolean,
    val overLimit: Int,
)

private data class SongKey(
    val title: String,
    val artists: List<String>,
)

private fun SpotifyTrack.key() = SongKey(title.lowercase(), artists.map(String::lowercase))

/**
 * Finds each listed song with [search] and hands every playlist that found anything to [save], in the
 * files' order with its songs in Spotify's order. A song listed in several playlists is searched once.
 * [save] gets the playlist's place among the saved ones, which keeps their creation times apart.
 */
internal suspend fun matchSpotifyPlaylists(
    files: List<SpotifyPlaylistFile>,
    search: suspend (SpotifyTrack) -> Result<MusicTrack?>,
    save: suspend (name: String, tracks: List<MusicTrack>, index: Int) -> Unit,
    progress: (current: Int, total: Int) -> Unit,
    maxSongs: Int = SPOTIFY_MAX_SONGS_PER_IMPORT,
): SpotifyImportOutcome {
    var room = maxSongs
    var overLimit = 0
    val playlists =
        files.map { file ->
            val taken = file.tracks.take(room)
            room -= taken.size
            overLimit += file.overLimit + file.tracks.size - taken.size
            file.copy(tracks = taken)
        }

    val songs = playlists.flatMap { it.tracks }.distinctBy { it.key() }
    val found = HashMap<SongKey, MusicTrack>()
    val searched = HashSet<SongKey>()
    var failuresInARow = 0
    var stoppedEarly = false
    progress(0, songs.size)
    for (round in songs.chunked(SPOTIFY_SEARCHES_AT_ONCE)) {
        val results = coroutineScope { round.map { song -> async { searchSafely(search, song) } }.awaitAll() }
        round.zip(results).forEach { (song, result) ->
            searched += song.key()
            val track = result.getOrNull()
            if (result.isSuccess) failuresInARow = 0 else failuresInARow++
            if (track != null) found[song.key()] = track
        }
        progress(searched.size, songs.size)
        if (failuresInARow >= SPOTIFY_FAILURES_BEFORE_STOP) {
            stoppedEarly = true
            break
        }
    }

    var saved = 0
    var matched = 0
    val misses = LinkedHashMap<SongKey, ImportMiss>()
    playlists.forEach { playlist ->
        val tracks = playlist.tracks.mapNotNull { found[it.key()] }
        matched += tracks.size
        playlist.tracks
            .filter { it.key() in searched && it.key() !in found }
            .forEach { song -> misses.getOrPut(song.key()) { ImportMiss(song.title, song.artists.joinToString(", "), playlist.name) } }
        val unique = tracks.distinctBy(MusicTrack::videoId)
        if (unique.isNotEmpty()) save(playlist.name, unique, saved++)
    }
    return SpotifyImportOutcome(
        playlists = saved,
        matched = matched,
        total = playlists.sumOf { it.tracks.size },
        misses = misses.values.toList(),
        stoppedEarly = stoppedEarly,
        overLimit = overLimit,
    )
}

private suspend fun searchSafely(
    search: suspend (SpotifyTrack) -> Result<MusicTrack?>,
    song: SpotifyTrack,
): Result<MusicTrack?> =
    try {
        search(song)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
