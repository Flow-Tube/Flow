package io.github.aedev.flow.data.local

import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

/** One song a Spotify playlist lists. [durationSeconds] is 0 when the file doesn't say. */
internal data class SpotifyTrack(
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationSeconds: Int,
)

/**
 * One exported playlist: named after its file, its songs in Spotify's order. [skipped] counts local
 * files and podcast episodes, which have no YouTube Music recording; [overLimit] the songs past
 * [SPOTIFY_MAX_SONGS_PER_PLAYLIST].
 */
internal data class SpotifyPlaylistFile(
    val name: String,
    val tracks: List<SpotifyTrack>,
    val skipped: Int = 0,
    val overLimit: Int = 0,
)

internal const val SPOTIFY_MAX_SONGS_PER_PLAYLIST = 10_000

private class Columns(
    val uri: Int?,
    val title: Int,
    val artists: Int,
    val album: Int?,
    val duration: Int?,
)

// Exportify's own column order; its headers are translated, so a file in another language is read by place.
private val ExportifyColumns = Columns(uri = 0, title = 1, artists = 3, album = 5, duration = 12)
private const val EXPORTIFY_MIN_COLUMNS = 19
private const val SPOTIFY_URI = "spotify:"
private val NoRecordingUris = listOf("spotify:local:", "spotify:episode:")
private const val SAVED_ALBUMS = "saved_albums.csv"
private const val ZIP_MAGIC_FIRST = 'P'.code
private const val ZIP_MAGIC_SECOND = 'K'.code

// Exportify joins a song's artists with ", " and writes a comma inside a name as "\,".
private val ARTIST_SEPARATOR = Regex("""(?<!\\), """)
private val UNDERSCORES = Regex("""_+""")
private val SPACES = Regex("""\s+""")

/**
 * Reads playlists exported by Exportify (exportify.app): one CSV per playlist, or the ZIP its
 * "Export All" makes, which also holds a saved_albums.csv that is not a playlist. A file it doesn't
 * recognise gives no playlist.
 */
internal object SpotifyCsv {
    fun read(
        fileName: String,
        input: InputStream,
        budget: YouTubeTakeoutCsvBudget,
    ): List<SpotifyPlaylistFile> {
        val stream = BufferedInputStream(input)
        stream.mark(2)
        val zipped = stream.read() == ZIP_MAGIC_FIRST && stream.read() == ZIP_MAGIC_SECOND
        stream.reset()
        return if (zipped) readZip(stream, budget) else listOfNotNull(readCsv(fileName, stream.bufferedReader(Charsets.UTF_8), budget))
    }

    fun readCsv(
        fileName: String,
        reader: BufferedReader,
        budget: YouTubeTakeoutCsvBudget,
    ): SpotifyPlaylistFile? {
        val csv = TakeoutCsvReader(reader, budget)
        val header = (csv.nextNonBlankRecord() as? CsvRecordResult.Record)?.fields ?: return null
        var row = csv.nextNonBlankRecord()
        val columns = columnsByName(header) ?: (row as? CsvRecordResult.Record)?.let { columnsByPlace(header, it.fields) } ?: return null
        val tracks = mutableListOf<SpotifyTrack>()
        var skipped = 0
        var overLimit = 0
        while (row is CsvRecordResult.Record) {
            val track = track(row.fields, columns)
            when {
                track == null -> {
                    skipped++
                }

                tracks.size >= SPOTIFY_MAX_SONGS_PER_PLAYLIST -> {
                    overLimit++
                }

                else -> {
                    tracks += track
                    csv.stageContent(track.title.length + track.artists.sumOf(String::length) + track.album.orEmpty().length)
                }
            }
            row = csv.nextNonBlankRecord()
        }
        csv.commitContent()
        return SpotifyPlaylistFile(playlistName(fileName), tracks, skipped, overLimit)
    }

    /** "liked_songs.csv" reads as "Liked songs". */
    fun playlistName(fileName: String): String =
        fileName
            .substringAfterLast('/')
            .let { if (it.endsWith(".csv", ignoreCase = true)) it.dropLast(".csv".length) else it }
            .replace(UNDERSCORES, " ")
            .replace(SPACES, " ")
            .trim()
            .replaceFirstChar { it.titlecase(Locale.ROOT) }

    fun artists(cell: String): List<String> =
        cell
            .split(ARTIST_SEPARATOR)
            .map { it.replace("\\,", ",").trim() }
            .filter(String::isNotEmpty)

    private fun readZip(
        input: InputStream,
        budget: YouTubeTakeoutCsvBudget,
    ): List<SpotifyPlaylistFile> {
        val playlists = mutableListOf<SpotifyPlaylistFile>()
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val name = entry.name.substringAfterLast('/')
                val playlist =
                    !entry.isDirectory &&
                        name.endsWith(".csv", ignoreCase = true) &&
                        !name.equals(SAVED_ALBUMS, ignoreCase = true) &&
                        // macOS adds a "._name.csv" of file attributes beside each file it zips.
                        !name.startsWith("._")
                if (playlist) {
                    budget.startEntry()
                    readCsv(name, zip.bufferedReader(Charsets.UTF_8), budget)?.let(playlists::add)
                }
                entry = zip.nextEntry
            }
        }
        return playlists
    }

    private fun columnsByName(header: List<String>): Columns? {
        val names = header.map(String::trim)
        val title = names.indexOf("Track Name").takeIf { it >= 0 } ?: return null
        val artists = names.indexOf("Artist Name(s)").takeIf { it >= 0 } ?: return null
        val duration = names.indexOf("Track Duration (ms)").takeIf { it >= 0 } ?: names.indexOf("Duration (ms)").takeIf { it >= 0 }
        return Columns(
            uri = names.indexOf("Track URI").takeIf { it >= 0 },
            title = title,
            artists = artists,
            album = names.indexOf("Album Name").takeIf { it >= 0 },
            duration = duration,
        )
    }

    private fun columnsByPlace(
        header: List<String>,
        firstRow: List<String>,
    ): Columns? =
        ExportifyColumns.takeIf {
            header.size >= EXPORTIFY_MIN_COLUMNS && firstRow.size >= EXPORTIFY_MIN_COLUMNS && firstRow[0].trim().startsWith(SPOTIFY_URI)
        }

    private fun track(
        fields: List<String>,
        columns: Columns,
    ): SpotifyTrack? {
        val uri =
            columns.uri
                ?.let(fields::getOrNull)
                ?.trim()
                .orEmpty()
        if (NoRecordingUris.any(uri::startsWith)) return null
        val title = fields.getOrNull(columns.title)?.trim().orEmpty()
        if (title.isEmpty()) return null
        val milliseconds =
            columns.duration
                ?.let(fields::getOrNull)
                ?.trim()
                ?.toLongOrNull() ?: 0L
        return SpotifyTrack(
            title = title,
            artists = artists(fields.getOrNull(columns.artists).orEmpty()),
            album =
                columns.album
                    ?.let(fields::getOrNull)
                    ?.trim()
                    ?.ifEmpty { null },
            durationSeconds = ((milliseconds + MS_HALF_SECOND) / MS_PER_SECOND).toInt().coerceAtLeast(0),
        )
    }

    private const val MS_PER_SECOND = 1_000L
    private const val MS_HALF_SECOND = 500L
}
