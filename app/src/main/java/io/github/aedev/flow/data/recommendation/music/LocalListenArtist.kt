package io.github.aedev.flow.data.recommendation.music

import io.github.aedev.flow.utils.foldForSearch

/**
 * The recap key for a device song's [artist]. A file only has a name, so when an artist of the same
 * name, ignoring case and accents, is already in [knownNames] (key to name) the file joins it, a
 * channel-keyed one first; otherwise it is keyed by name, as any name-only artist is.
 */
internal fun localArtistKey(
    artist: String,
    knownNames: Map<String, String>,
): String {
    val folded = artist.foldForSearch().trim()
    val matches = knownNames.filterValues { it.foldForSearch().trim() == folded }.keys
    return matches.firstOrNull(::isIdKeyedArtist) ?: matches.firstOrNull() ?: musicArtistKey(null, artist)
}
