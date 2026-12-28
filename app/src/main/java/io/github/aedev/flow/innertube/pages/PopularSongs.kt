package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.Artist
import io.github.aedev.flow.innertube.models.SongItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val LIST_MODEL = "musicListItemCarouselModel"
private const val SEPARATOR = " • "

private const val SONG_ROWS =
    "contents.singleColumnBrowseResultsRenderer.tabs.tabRenderer.content.sectionListRenderer.contents.itemSectionRenderer" +
        ".contents.elementRenderer.newElement.type.componentType.model.$LIST_MODEL.items"

/** Everything [popularSongs] reads: about 2 KB of an answer that is otherwise several megabytes. */
internal val POPULAR_SONGS_FIELDS =
    listOf(
        "title",
        "subtitle",
        "thumbnail.image.sources.url",
        "onTap.innertubeCommand.watchEndpoint.videoId",
        "musicInlineBadges.iconName",
    ).joinToString(",") { "$SONG_ROWS.$it" }

/**
 * The top songs of an artist page as the YouTube Music app gets it: up to 20, where the website gets
 * five. The page can hold other lists of the same shape (a live stream, say), so the list is the one
 * that shares a song with [known], the website's five.
 */
internal fun popularSongs(
    response: JsonObject,
    known: Set<String>,
): List<SongItem> =
    response
        .all(LIST_MODEL)
        .map { model -> (model["items"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.toSong() } }
        .firstOrNull { songs -> songs.any { it.id in known } }
        .orEmpty()

private fun JsonObject.toSong(): SongItem? {
    val lines = string("subtitle")?.split(SEPARATOR).orEmpty()
    return SongItem(
        id = objectAt("onTap")?.objectAt("innertubeCommand")?.objectAt("watchEndpoint")?.string("videoId") ?: return null,
        title = string("title") ?: return null,
        artists = listOfNotNull(lines.firstOrNull()?.let { Artist(name = it, id = null) }),
        thumbnail =
            (objectAt("thumbnail")?.objectAt("image")?.get("sources") as? JsonArray)
                ?.lastOrNull()
                ?.let { (it as? JsonObject)?.string("url") }
                ?: return null,
        explicit =
            (get("musicInlineBadges") as? JsonArray)
                .orEmpty()
                .any { (it as? JsonObject)?.string("iconName")?.contains("explicit") == true },
        viewCountText = lines.drop(1).lastOrNull(),
    )
}

private fun JsonElement.all(key: String): List<JsonObject> =
    when (this) {
        is JsonObject -> flatMap { (name, value) -> if (name == key) listOfNotNull(value as? JsonObject) else value.all(key) }
        is JsonArray -> flatMap { it.all(key) }
        else -> emptyList()
    }

private fun JsonObject.objectAt(key: String): JsonObject? = get(key) as? JsonObject

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull
