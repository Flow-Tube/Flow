package io.github.aedev.flow.data.music.similarity

import io.github.aedev.flow.data.scrobble.matchKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** A recording as the ListenBrainz labs recording-search and similar-recordings datasets list it. */
internal data class LabsRecording(
    val mbid: String,
    val title: String,
    val artist: String,
)

internal fun parseLabsRecordings(json: String): List<LabsRecording> =
    (Json.parseToJsonElement(json) as? JsonArray).orEmpty().mapNotNull { element ->
        val row = element as? JsonObject ?: return@mapNotNull null
        val title = row.text("recording_name") ?: return@mapNotNull null
        val artist = row.text("artist_credit_name") ?: return@mapNotNull null
        LabsRecording(mbid = row.text("recording_mbid").orEmpty(), title = title, artist = artist)
    }

internal fun parseLabsSimilarArtists(json: String): List<String> =
    (Json.parseToJsonElement(json) as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("name") }

/** The search hit whose name is [name], or a perfect-score hit when none is. */
internal fun parseMusicBrainzArtistId(
    json: String,
    name: String,
): String? {
    val hits = (Json.parseToJsonElement(json).jsonObject["artists"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    val wanted = name.matchKey()
    val hit =
        hits.firstOrNull { it.text("name")?.matchKey() == wanted }
            ?: hits.firstOrNull { (it["score"] as? JsonPrimitive)?.intOrNull == PERFECT_SCORE }
    return hit?.text("id")
}

internal fun parseMusicBrainzArtist(json: String): ArtistFacts {
    val artist = Json.parseToJsonElement(json).jsonObject
    val genres =
        (artist["genres"] as? JsonArray)
            .orEmpty()
            .mapNotNull { it as? JsonObject }
            .sortedByDescending { (it["count"] as? JsonPrimitive)?.intOrNull ?: 0 }
            .mapNotNull { it.text("name") }
    val links =
        (artist["relations"] as? JsonArray)
            .orEmpty()
            .mapNotNull { it as? JsonObject }
            .mapNotNull { relation ->
                val kind = relation.text("type")?.takeIf { it in OFFICIAL_LINK_KINDS } ?: return@mapNotNull null
                val url = (relation["url"] as? JsonObject)?.text("resource") ?: return@mapNotNull null
                ArtistLink(kind, url)
            }.distinctBy { it.url }
    return ArtistFacts(
        type = artist.text("type"),
        area = (artist["area"] as? JsonObject)?.text("name"),
        beginArea = (artist["begin-area"] as? JsonObject)?.text("name"),
        beginDate = (artist["life-span"] as? JsonObject)?.text("begin"),
        genres = genres,
        links = links,
    )
}

/** The hit by [artist] whose title matches [title], else the first hit by [artist]. */
internal fun pickRecording(
    hits: List<LabsRecording>,
    artist: String,
    title: String,
): LabsRecording? {
    val wantedArtist = artist.matchKey()
    val byArtist = hits.filter { it.mbid.isNotEmpty() && wantedArtist in it.artist.matchKey() }
    val wantedTitle = title.matchKey()
    return byArtist.firstOrNull { it.title.matchKey() == wantedTitle } ?: byArtist.firstOrNull()
}

/**
 * Takes one song per artist in turn, best first, so one artist cannot fill the list; repeats of a
 * song are dropped.
 */
internal fun spreadByArtist(
    songs: List<Pair<String, String>>,
    limit: Int,
): List<Pair<String, String>> {
    val byArtist =
        songs
            .distinctBy { (artist, title) -> artist.matchKey() to title.matchKey() }
            .groupBy { (artist, _) -> artist.matchKey() }
            .values
    val longest = byArtist.maxOfOrNull { it.size } ?: 0
    return (0 until longest).flatMap { round -> byArtist.mapNotNull { it.getOrNull(round) } }.take(limit)
}

private fun JsonObject.text(key: String): String? =
    (this[key] as? JsonPrimitive)
        ?.takeIf {
            it.isString
        }?.content
        ?.takeIf(String::isNotBlank)

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()

private const val PERFECT_SCORE = 100

private val OFFICIAL_LINK_KINDS =
    setOf("official homepage", "social network", "video channel", "youtube", "bandcamp", "soundcloud", "free streaming", "streaming")
