package io.github.aedev.flow.innertube.pages

import kotlinx.serialization.json.JsonObject

/** A playlist song as YouTube's compact list of the whole playlist names it: no artwork and no length. */
data class PlaylistSongEntry(
    val videoId: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
)

/** Every song of the playlist, in its order; songs that are no longer available are left out by YouTube. */
internal fun playlistSongEntries(response: JsonObject): List<PlaylistSongEntry> =
    response["tracks"].arrayOrNull().orEmpty().mapNotNull { element ->
        val track = element.objectOrNull()
        PlaylistSongEntry(
            videoId = track?.get("videoId").stringOrNull() ?: return@mapNotNull null,
            title = track?.get("trackName").stringOrNull() ?: return@mapNotNull null,
            artists =
                track
                    ?.get("artistNames")
                    .arrayOrNull()
                    .orEmpty()
                    .mapNotNull { it.stringOrNull() },
            album = track?.get("albumName").stringOrNull(),
        )
    }
