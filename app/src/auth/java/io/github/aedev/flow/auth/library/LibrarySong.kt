package io.github.aedev.flow.auth.library

import io.github.aedev.flow.data.account.historyDay
import io.github.aedev.flow.data.model.Video
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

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
            timestamp = 0L,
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
                "LIBRARY_ADD", "BOOKMARK_BORDER" -> "toggledServiceEndpoint"
                "LIBRARY_SAVED", "LIBRARY_REMOVE", "BOOKMARK" -> "defaultServiceEndpoint"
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
        ?.let { it["musicResponsiveListItemFlexColumnRenderer"] ?: it["musicResponsiveListItemFixedColumnRenderer"] }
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

/** The songs of an `FEmusic_history` page whose section names a day, newest first, each once under the day it was last played. */
internal fun parseMusicHistory(
    body: JsonElement,
    today: LocalDate,
): List<Pair<Video, LocalDate>> {
    val played = mutableListOf<Pair<Video, LocalDate>>()
    body.each("musicShelfRenderer") { shelf ->
        val title = shelf["title"]?.firstString("text") ?: return@each
        val day = historyDay(title, today) ?: return@each
        shelf["contents"]?.let(::parseLibrarySongs).orEmpty().mapTo(played) { it.video to day }
    }
    return played.distinctBy { it.first.id }
}
