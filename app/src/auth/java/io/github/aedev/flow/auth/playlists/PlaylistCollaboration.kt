package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val SET_CLOSED = "ACTION_SET_CLOSED_TO_CONTRIBUTIONS"

/** Opens the playlist to collaborators or closes it, which also removes them. */
internal fun collaborationAction(collaborative: Boolean): JsonObject =
    buildJsonObject {
        put("action", SET_CLOSED)
        put("closedToContributions", !collaborative)
    }

internal fun inviteLinkAction(): JsonObject = playlistAction("ACTION_CREATE_COLLABORATION_INVITE_LINK")

internal suspend fun YouTubeAccounts.readCollaboration(playlistId: String): Boolean? {
    val answer = call("playlist/get_settings_editor", buildJsonObject { put("playlistId", playlistId) }, CallPurpose.PERSONAL)
    return (answer as? SignedResult.Ok)?.body?.let(::parseCollaboration)
}

/** The state of the collaborators switch in a `playlist/get_settings_editor` body; null when it offers none. */
internal fun parseCollaboration(body: JsonElement): Boolean? {
    val switches = mutableListOf<JsonObject>()
    body.walk { node -> node["toggleFormFieldRenderer"].objectOrNull()?.let(switches::add) }
    val switch =
        switches.firstOrNull { field ->
            var opens = false
            field["toggleOnAction"]?.walk { if (it["action"].stringOrNull() == SET_CLOSED) opens = true }
            opens
        } ?: return null
    return (switch["toggled"] as? JsonPrimitive)?.booleanOrNull
}

/** The invite link in an answer to [inviteLinkAction]: the playlist's own link with the token that lets others join. */
internal fun parseInviteLink(body: JsonElement): String? {
    var link: String? = null
    body.walk { node ->
        node.values.forEach { value ->
            val text = value.stringOrNull()
            if (link == null && text != null && text.startsWith("https://") && InviteToken.containsMatchIn(text)) link = text
        }
    }
    return link
}

private val InviteToken = Regex("[?&]jct=[^&]+")

private fun JsonElement.walk(visit: (JsonObject) -> Unit) {
    when (this) {
        is JsonObject -> {
            visit(this)
            values.forEach { it.walk(visit) }
        }

        is JsonArray -> {
            forEach { it.walk(visit) }
        }

        else -> {
            Unit
        }
    }
}
