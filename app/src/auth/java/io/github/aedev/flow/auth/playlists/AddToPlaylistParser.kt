package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import io.github.aedev.flow.innertube.pages.youtubeText
import kotlinx.serialization.json.JsonObject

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
