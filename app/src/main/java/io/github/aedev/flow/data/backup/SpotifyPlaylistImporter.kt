package io.github.aedev.flow.data.backup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.aedev.flow.R
import io.github.aedev.flow.data.local.PlaylistRepository
import io.github.aedev.flow.data.local.SpotifyCsv
import io.github.aedev.flow.data.local.SpotifyPlaylistFile
import io.github.aedev.flow.data.local.YouTubeTakeoutCsvBudget
import io.github.aedev.flow.data.music.YtMusicMatcher
import io.github.aedev.flow.data.music.model.toPlaylistVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brings Spotify playlists over from Exportify files, without a Spotify account: each song is looked
 * up on YouTube Music and the playlist is saved as a music playlist of the recordings found. Liked
 * Songs arrives as a playlist like any other; nothing here likes a song or teaches the recommendations.
 */
@Singleton
class SpotifyPlaylistImporter
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val playlists: PlaylistRepository,
        private val matcher: YtMusicMatcher,
    ) {
        internal suspend fun import(
            uris: List<Uri>,
            progress: (current: Int, total: Int) -> Unit,
        ): Result<SpotifyImportOutcome> {
            val files = withContext(Dispatchers.IO) { read(uris) }
            if (files.none { it.tracks.isNotEmpty() }) return Result.failure(IllegalArgumentException(NO_SPOTIFY_SONGS))
            val description = context.getString(R.string.spotify_playlist_description)
            val now = System.currentTimeMillis()
            return Result.success(
                matchSpotifyPlaylists(
                    files = files,
                    search = { song -> matcher.findRecording(song.title, song.artists, song.album, song.durationSeconds) },
                    save = { name, tracks, index ->
                        val createdAt = now + index
                        playlists.importPlaylist(
                            name,
                            description,
                            tracks.map { it.toPlaylistVideo(createdAt) },
                            isMusic = true,
                            createdAt = createdAt,
                        )
                    },
                    progress = progress,
                ),
            )
        }

        private fun read(uris: List<Uri>): List<SpotifyPlaylistFile> {
            val budget = YouTubeTakeoutCsvBudget()
            val fallbackName = context.getString(R.string.settings_backup_source_spotify)
            return uris.flatMap { uri ->
                val fileName = displayName(uri) ?: uri.lastPathSegment.orEmpty()
                context.contentResolver
                    .openInputStream(uri)
                    ?.use { SpotifyCsv.read(fileName, it, budget) }
                    .orEmpty()
                    .map { file -> if (file.name.isBlank()) file.copy(name = fallbackName) else file }
            }
        }

        private fun displayName(uri: Uri): String? =
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()

        internal companion object {
            const val NO_SPOTIFY_SONGS = "no_spotify_songs"
        }
    }
