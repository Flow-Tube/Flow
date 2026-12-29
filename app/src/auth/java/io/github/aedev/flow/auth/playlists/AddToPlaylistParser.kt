package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.channel.findFirstRenderer
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import io.github.aedev.flow.innertube.pages.youtubeText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** The playlists `playlist/get_add_to_playlist` offers, in the order YouTube lists them. */
internal fun parseAddToPlaylist(body: JsonObject): List<AccountPlaylistChoice> =
    body["contents"]
        .arrayOrNull()
        .orEmpty()
        .flatMap { content ->
            content
                .objectOrNull()
                ?.get("addToPlaylistRenderer")
                .objectOrNull()
                ?.get("playlists")
                .arrayOrNull()
                .orEmpty()
        }.mapNotNull { option ->
            val renderer = option.objectOrNull()?.get("playlistAddToOptionRenderer").objectOrNull() ?: return@mapNotNull null
            val id = renderer["playlistId"].stringOrNull()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            AccountPlaylistChoice(
                id = id,
                title = renderer["title"].youtubeText()?.takeIf(String::isNotBlank) ?: return@mapNotNull null,
                privacy = PlaylistPrivacy.entries.firstOrNull { it.name == renderer["privacy"].stringOrNull() },
                containsVideo = renderer["containsSelectedVideos"].stringOrNull() == "ALL",
            )
        }

/** The Episodes for Later entry in the YouTube Music menu of [videoId], from a `next` body; null when it is no episode. */
internal fun parseEpisodesForLater(
    body: JsonElement,
    videoId: String,
): AccountPlaylistChoice? {
    var choice: AccountPlaylistChoice? = null
    body.walk { node ->
        val entry = node["toggleMenuServiceItemRenderer"].objectOrNull() ?: return@walk
        var adds = false
        entry["defaultServiceEndpoint"]?.walk { command ->
            val edit = command["playlistEditEndpoint"].objectOrNull()
            if (edit?.get("playlistId").stringOrNull() == EPISODES_ID &&
                edit?.findFirstRenderer("addedVideoId").stringOrNull() == videoId
            ) {
                adds = true
            }
        }
        val title =
            entry["defaultText"]
                .objectOrNull()
                ?.get("runs")
                .arrayOrNull()
                ?.lastOrNull()
                .objectOrNull()
                ?.get("text")
                .stringOrNull()
        if (adds && title != null) {
            choice =
                AccountPlaylistChoice(
                    id = EPISODES_ID,
                    title = title,
                    privacy = null,
                    containsVideo = (entry["isToggled"] as? JsonPrimitive)?.booleanOrNull == true,
                )
        }
    }
    return choice
}

private const val EPISODES_ID = "SE"
