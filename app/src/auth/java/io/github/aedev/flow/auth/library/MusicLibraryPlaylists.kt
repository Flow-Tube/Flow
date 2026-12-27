package io.github.aedev.flow.auth.library

import io.github.aedev.flow.data.account.AccountLibraryPlaylist
import io.github.aedev.flow.data.model.PlaylistInfo
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private val CountPattern = Regex("""(\d[\d,.\s]*)""")

/**
 * The playlists in the account's YouTube Music library, from `FEmusic_liked_playlists`. A playlist the account made
 * names no other channel in its subtitle; one it saved links the channel that made it. Liked music and episodes are
 * Flow lists of their own, so they are left out.
 */
internal fun parseMusicLibraryPlaylists(body: JsonElement): List<AccountLibraryPlaylist> {
    val playlists = mutableListOf<AccountLibraryPlaylist>()
    body.collect("musicTwoRowItemRenderer") { renderer -> renderer.toLibraryPlaylist()?.let(playlists::add) }
    return playlists.distinctBy { it.playlist.id }
}

private fun JsonObject.toLibraryPlaylist(): AccountLibraryPlaylist? {
    val browseId =
        this["navigationEndpoint"]
            .objectOrNull()
            ?.get("browseEndpoint")
            .objectOrNull()
            ?.get("browseId")
            .stringOrNull() ?: return null
    if (!browseId.startsWith("VL")) return null
    val id = browseId.removePrefix("VL")
    if (id in AccountLists) return null
    val title = this["title"].runsText()?.takeIf(String::isNotBlank) ?: return null
    val subtitleRuns =
        this["subtitle"]
            .objectOrNull()
            ?.get("runs")
            .arrayOrNull()
            .orEmpty()
            .mapNotNull { it.objectOrNull() }
    val ownerLinked =
        subtitleRuns.any { run ->
            run["navigationEndpoint"]
                .objectOrNull()
                ?.get("browseEndpoint")
                .objectOrNull()
                ?.get("browseId")
                .stringOrNull()
                ?.startsWith("UC") == true
        }
    val count =
        subtitleRuns
            .mapNotNull { it["text"].stringOrNull() }
            .lastOrNull { CountPattern.containsMatchIn(it) }
            ?.let {
                CountPattern
                    .find(it)
                    ?.value
                    ?.filter(Char::isDigit)
                    ?.toIntOrNull()
            } ?: 0
    val thumbnail = largestThumbnail()
    return AccountLibraryPlaylist(
        PlaylistInfo(
            id = id,
            name = title,
            description = "",
            videoCount = count,
            thumbnailUrl = thumbnail,
            isPrivate = false,
            createdAt = 0L,
        ),
        isOwn = !ownerLinked,
    )
}

/** An album in the account's YouTube Music library: its browse id, the playlist id that saves it, and its card. */
internal data class LibraryAlbum(
    val browseId: String,
    val playlistId: String?,
    val title: String,
    val thumbnailUrl: String,
)

/** The albums in the account's YouTube Music library, from `FEmusic_liked_albums`. */
internal fun parseMusicLibraryAlbums(body: JsonElement): List<LibraryAlbum> {
    val albums = mutableListOf<LibraryAlbum>()
    body.collect("musicTwoRowItemRenderer") { renderer ->
        val browseId =
            renderer["navigationEndpoint"]
                .objectOrNull()
                ?.get("browseEndpoint")
                .objectOrNull()
                ?.get("browseId")
                .stringOrNull()
                ?.takeIf { it.startsWith("MPRE") } ?: return@collect
        var playlistId: String? = null
        renderer.collect("watchPlaylistEndpoint") { endpoint -> playlistId = playlistId ?: endpoint["playlistId"].stringOrNull() }
        albums +=
            LibraryAlbum(
                browseId = browseId,
                playlistId = playlistId,
                title = renderer["title"].runsText().orEmpty(),
                thumbnailUrl = renderer.largestThumbnail(),
            )
    }
    return albums.distinctBy { it.browseId }
}

/** The album as one of the account's saved music playlists, opened by its browse id. */
internal fun LibraryAlbum.asLibraryPlaylist(): AccountLibraryPlaylist = libraryCard(browseId, title, thumbnailUrl)

/**
 * The podcasts in the account's YouTube Music library, from `FEmusic_library_non_music_audio_list`: each show as the
 * playlist of its episodes, and YouTube's own episode lists, such as Episodes for Later. "Add podcast" opens nothing.
 */
internal fun parseMusicLibraryPodcasts(body: JsonElement): List<AccountLibraryPlaylist> {
    val podcasts = mutableListOf<AccountLibraryPlaylist>()
    body.collect("musicTwoRowItemRenderer") { renderer ->
        var browseId: String? = null
        listOf(renderer["navigationEndpoint"], renderer["title"]).forEach { source ->
            source.collect("browseEndpoint") { endpoint -> browseId = browseId ?: endpoint["browseId"].stringOrNull() }
        }
        val id = PodcastPrefixes.firstNotNullOfOrNull { prefix -> browseId?.takeIf { it.startsWith(prefix) }?.removePrefix(prefix) }
        val title = renderer["title"].runsText()?.takeIf(String::isNotBlank)
        if (id != null && title != null) podcasts += libraryCard(id, title, renderer.largestThumbnail())
    }
    return podcasts.distinctBy { it.playlist.id }
}

private val PodcastPrefixes = listOf("MPSP", "VL")

private fun libraryCard(
    id: String,
    title: String,
    thumbnailUrl: String,
) = AccountLibraryPlaylist(
    PlaylistInfo(
        id = id,
        name = title,
        description = "",
        videoCount = 0,
        thumbnailUrl = thumbnailUrl,
        isPrivate = false,
        createdAt = 0L,
    ),
    isOwn = false,
)

/** The token for a YouTube Music library page's next page, if it has one. */
internal fun libraryContinuation(body: JsonElement): String? {
    var token: String? = null
    body.collect("nextContinuationData") { data -> if (token == null) token = data["continuation"].stringOrNull() }
    return token
}

private fun JsonObject.largestThumbnail(): String =
    this["thumbnailRenderer"]
        .objectOrNull()
        ?.get("musicThumbnailRenderer")
        .objectOrNull()
        ?.get("thumbnail")
        .objectOrNull()
        ?.get("thumbnails")
        .arrayOrNull()
        ?.lastOrNull()
        .objectOrNull()
        ?.get("url")
        .stringOrNull()
        .orEmpty()

private val AccountLists = setOf("LM", "LL", "WL", "SE")

private fun JsonElement?.runsText(): String? =
    objectOrNull()
        ?.get("runs")
        .arrayOrNull()
        ?.joinToString("") {
            it
                .objectOrNull()
                ?.get("text")
                .stringOrNull()
                .orEmpty()
        }

private fun JsonElement?.collect(
    key: String,
    action: (JsonObject) -> Unit,
) {
    when (this) {
        is JsonObject -> {
            this[key].objectOrNull()?.let(action)
            values.forEach { it.collect(key, action) }
        }

        is JsonArray -> {
            forEach { it.collect(key, action) }
        }

        else -> {
            Unit
        }
    }
}
