package io.github.aedev.flow.data.localmedia

/** What MediaStore says one song is credited to: its own artist tag, if it has one, and its folder. */
internal data class SongCredit(
    val artistTag: String?,
    val folderName: String,
)

/**
 * The artist a device song is credited with outside the player: the artist the player [shown], unless
 * that is only the song's folder standing in for a missing tag (see [toMusicTrack]).
 */
internal fun SongCredit.artistFor(shown: String): String? {
    val artist = shown.trim()
    return artist.takeIf { it.isNotEmpty() && (artistTag != null || it != folderName.trim()) }
}
