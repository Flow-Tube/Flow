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
    val thumbnail =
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

/**
 * The albums in the account's YouTube Music library, from `FEmusic_liked_albums`, each by both its browse id and its
 * playlist id, so either finds it.
 */
internal fun parseMusicLibraryAlbumIds(body: JsonElement): Set<String> {
    val ids = HashSet<String>()
    body.collect("musicTwoRowItemRenderer") { renderer ->
        val browseId =
            renderer["navigationEndpoint"]
                .objectOrNull()
                ?.get("browseEndpoint")
                .objectOrNull()
                ?.get("browseId")
                .stringOrNull()
                ?.takeIf { it.startsWith("MPRE") } ?: return@collect
        ids += browseId
        renderer.collect("watchPlaylistEndpoint") { endpoint -> endpoint["playlistId"].stringOrNull()?.let(ids::add) }
    }
    return ids
}

/** The token for a YouTube Music library page's next page, if it has one. */
internal fun libraryContinuation(body: JsonElement): String? {
    var token: String? = null
    body.collect("nextContinuationData") { data -> if (token == null) token = data["continuation"].stringOrNull() }
    return token
}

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
