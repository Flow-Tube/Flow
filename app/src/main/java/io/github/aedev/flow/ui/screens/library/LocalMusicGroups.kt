package io.github.aedev.flow.ui.screens.library

import io.github.aedev.flow.data.localmedia.LocalMediaItem
import java.util.Locale

private const val ALBUM_PREFIX = "album:"
private const val ARTIST_PREFIX = "artist:"

/**
 * Songs by album, named A to Z, each in track order so an album plays as it was released. MediaStore
 * gives an untagged song its folder's name as the album; one with no album at all joins its folder.
 */
fun List<LocalMediaItem>.albums(): List<LocalFolder> =
    groupBy { song -> if (song.albumId != 0L) "$ALBUM_PREFIX${song.albumId}" else "$ALBUM_PREFIX${song.folderId}" }
        .map { (id, songs) ->
            val first = songs.first()
            LocalFolder(
                id = id,
                name = first.album.ifBlank { first.folderName },
                items = songs.sortedWith(trackOrder),
                subtitle = songs.creditedArtist(),
            )
        }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

/**
 * Songs by album artist, or by artist without one, named A to Z, each artist's songs album by album.
 * Songs tagged with neither share one group with an empty name, listed last, for the screen to name.
 */
fun List<LocalMediaItem>.artists(): List<LocalFolder> =
    groupBy { song -> ARTIST_PREFIX + song.creditedArtist().lowercase(Locale.ROOT) }
        .map { (id, songs) ->
            LocalFolder(
                id = id,
                name = songs.first().creditedArtist(),
                items = songs.sortedWith(compareBy<LocalMediaItem, String>(String.CASE_INSENSITIVE_ORDER) { it.album }.then(trackOrder)),
            )
        }.sortedWith(compareBy<LocalFolder> { it.name.isEmpty() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

/** Whether [groupId] names an album, whose songs keep their track order whatever the sort. */
fun isAlbumGroup(groupId: String?): Boolean = groupId?.startsWith(ALBUM_PREFIX) == true

private const val DISC_FACTOR = 1000

/**
 * MediaStore's track number carries the disc too (1002 is disc 1, track 2), but files tagged
 * without a disc give a bare track, so a missing disc counts as the first.
 */
internal val trackOrder: Comparator<LocalMediaItem> =
    compareBy<LocalMediaItem> {
        if (it.track > 0) (it.track / DISC_FACTOR).coerceAtLeast(1) * DISC_FACTOR + it.track % DISC_FACTOR else Int.MAX_VALUE
    }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }

internal fun LocalMediaItem.creditedArtist(): String = albumArtist.ifBlank { artist }

/** Albums by name, untagged songs last, each album's songs in track order. */
internal val albumOrder: Comparator<LocalMediaItem> =
    compareBy<LocalMediaItem> { it.album.isEmpty() }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.album }
        .thenBy { it.albumId }
        .then(trackOrder)

/** The album's artist when every tagged song agrees on one, else empty. */
private fun List<LocalMediaItem>.creditedArtist(): String =
    map { it.creditedArtist() }
        .filter(String::isNotEmpty)
        .distinct()
        .singleOrNull()
        .orEmpty()
