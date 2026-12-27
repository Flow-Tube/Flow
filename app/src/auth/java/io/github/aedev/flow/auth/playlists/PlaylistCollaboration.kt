package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.pages.channel.findFirstRenderer
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.Base64

private const val SET_CLOSED = "ACTION_SET_CLOSED_TO_CONTRIBUTIONS"

/** Opens the playlist to collaborators or closes it, which also removes them. */
internal fun collaborationAction(collaborative: Boolean): JsonObject =
    buildJsonObject {
        put("action", SET_CLOSED)
        put("closedToContributions", !collaborative)
    }

internal fun inviteLinkAction(): JsonObject = playlistAction("ACTION_CREATE_COLLABORATION_INVITE_LINK")

internal suspend fun YouTubeAccounts.readCollaboration(playlistId: String): Boolean? {
    val fields =
        buildJsonObject {
            put("panelId", "PAplaylist_collaborate")
            put("params", collaboratePanelParams(playlistId))
        }
    return (call("get_panel", fields, CallPurpose.PERSONAL) as? SignedResult.Ok)?.body?.let(::parseCollaboration)
}

/** Names the playlist whose Collaborate panel to read: field 138 holding the id as field 1. */
internal fun collaboratePanelParams(playlistId: String): String {
    val id = playlistId.encodeToByteArray()
    val message = byteArrayOf(0xD2.toByte(), 0x08, (id.size + 2).toByte(), 0x0A, id.size.toByte()) + id
    return Base64.getUrlEncoder().encodeToString(message)
}

/** The state of the Collaborate switch in that panel; null when YouTube offers none, as for a private playlist. */
internal fun parseCollaboration(body: JsonElement): Boolean? {
    val switch = body.findFirstRenderer("collaboratePlaylistCollaborationSetting")?.findFirstRenderer("switchListItemViewModel")
    return (switch.objectOrNull()?.get("switchedOnByDefault") as? JsonPrimitive)?.booleanOrNull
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

internal fun JsonElement.walk(visit: (JsonObject) -> Unit) {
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
