package io.github.aedev.flow.auth.library

import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A song in the account's YouTube Music library, and the token that takes it out again. */
internal data class LibrarySong(
    val video: Video,
    val removeToken: String?,
)

/** The songs in a page of the account's YouTube Music library, from `FEmusic_liked_videos`. */
internal fun parseLibrarySongs(body: JsonElement): List<LibrarySong> {
    val songs = mutableListOf<LibrarySong>()
    body.each("musicResponsiveListItemRenderer") { item -> item.toLibrarySong()?.let(songs::add) }
    return songs.distinctBy { it.video.id }
}

/**
 * Every channel id in a page of the account's YouTube Music library artists, from `FEmusic_library_corpus_artists`: each
 * artist's page id and any channel its item names to subscribe to.
 */
internal fun parseLibraryArtistIds(body: JsonElement): Set<String> {
    val ids = HashSet<String>()
    body.each("musicResponsiveListItemRenderer") { item ->
        item.eachString { key, value -> if ((key == "browseId" || key == "channelId") && value.startsWith("UC")) ids += value }
    }
    return ids
}

private fun JsonObject.toLibrarySong(): LibrarySong? {
    val videoId =
        this["playlistItemData"].objectOrNull()?.get("videoId").stringOrNull()
            ?: firstString("videoId")
            ?: return null
    val columns = this["flexColumns"].arrayOrNull().orEmpty().map { it.columnRuns() }
    val title =
        columns
            .getOrNull(0)
            ?.firstOrNull()
            ?.get("text")
            .stringOrNull() ?: return null
    val byline = columns.getOrNull(1).orEmpty()
    val artists = byline.filter { it.browseId()?.startsWith("UC") == true }
    val duration =
        this["fixedColumns"]
            .arrayOrNull()
            ?.firstOrNull()
            ?.columnRuns()
            ?.firstOrNull()
            ?.get("text")
            .stringOrNull()
            ?.let(::seconds) ?: 0
    val thumbnail =
        this["thumbnail"]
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
    return LibrarySong(
        Video(
            id = videoId,
            title = title,
            channelName =
                (artists.ifEmpty { byline.take(1) })
                    .joinToString(", ") { it["text"].stringOrNull().orEmpty() },
            channelId = artists.firstOrNull()?.browseId().orEmpty(),
            thumbnailUrl = thumbnail,
            duration = duration,
            viewCount = 0L,
            uploadDate = "",
            isMusic = true,
        ),
        removeToken = removeToken(),
    )
}

/**
 * The library toggle in the item's menu: its default action adds the song and the toggled one removes it, or the other
 * way round when YouTube shows it already saved.
 */
private fun JsonObject.removeToken(): String? {
    var token: String? = null
    each("toggleMenuServiceItemRenderer") { toggle ->
        val defaultIcon = toggle["defaultIcon"].objectOrNull()?.get("iconType").stringOrNull()
        val endpoint =
            when (defaultIcon) {
                "LIBRARY_ADD" -> "toggledServiceEndpoint"
                "LIBRARY_SAVED", "LIBRARY_REMOVE" -> "defaultServiceEndpoint"
                else -> return@each
            }
        token = token
            ?: toggle[endpoint]
                .objectOrNull()
                ?.get("feedbackEndpoint")
                .objectOrNull()
                ?.get("feedbackToken")
                .stringOrNull()
    }
    return token
}

private fun JsonElement.columnRuns(): List<JsonObject> =
    objectOrNull()
        ?.get("musicResponsiveListItemFlexColumnRenderer")
        .objectOrNull()
        ?.get("text")
        .objectOrNull()
        ?.get("runs")
        .arrayOrNull()
        ?.mapNotNull { it.objectOrNull() }
        .orEmpty()

private fun JsonObject.browseId(): String? =
    this["navigationEndpoint"]
        .objectOrNull()
        ?.get("browseEndpoint")
        .objectOrNull()
        ?.get("browseId")
        .stringOrNull()

private fun JsonObject.firstString(key: String): String? {
    var found: String? = null
    eachString { k, value -> if (found == null && k == key) found = value }
    return found
}

private fun seconds(text: String): Int? =
    text.split(':').fold(0) { total, part -> total * 60 + (part.trim().toIntOrNull() ?: return null) }.takeIf { text.contains(':') }

private fun JsonElement?.each(
    key: String,
    action: (JsonObject) -> Unit,
) {
    when (this) {
        is JsonObject -> {
            this[key].objectOrNull()?.let(action)
            values.forEach { it.each(key, action) }
        }

        is JsonArray -> {
            forEach { it.each(key, action) }
        }

        else -> {
            Unit
        }
    }
}

private fun JsonElement.eachString(action: (String, String) -> Unit) {
    when (this) {
        is JsonObject -> {
            forEach { (key, value) ->
                value.stringOrNull()?.let { action(key, it) }
                value.eachString(action)
            }
        }

        is JsonArray -> {
            forEach { it.eachString(action) }
        }

        else -> {
            Unit
        }
    }
}
