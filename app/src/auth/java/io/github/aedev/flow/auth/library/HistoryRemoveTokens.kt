package io.github.aedev.flow.auth.library

import io.github.aedev.flow.auth.playlists.walk
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * The "Remove from watch history" token of each video and Short on a page of the account's YouTube history, by video
 * id. Each item's menu carries exactly one feedback command, and it is that one.
 */
internal fun parseHistoryRemoveTokens(body: JsonElement): Map<String, String> {
    val tokens = HashMap<String, String>()

    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val item = (node["lockupViewModel"] ?: node["shortsLockupViewModel"]) as? JsonObject
                if (item != null) {
                    val id = item.text("contentId") ?: item.firstString("videoId")
                    val token = item.firstString("feedbackToken")
                    if (id != null && token != null) tokens.putIfAbsent(id, token)
                    return
                }
                node.values.forEach(::visit)
            }

            is JsonArray -> {
                node.forEach(::visit)
            }

            else -> {}
        }
    }
    visit(body)
    return tokens
}

/**
 * The "Remove from history" tokens of [songId] on YouTube Music's history page. A song's menu holds other tokens too, to
 * save or pin it, so the item is told by its icon, which is the same in every language.
 */
internal fun parseMusicHistoryRemoveTokens(
    body: JsonElement,
    songId: String,
): List<String> {
    val tokens = LinkedHashSet<String>()
    body.walk { node ->
        val row = node["musicResponsiveListItemRenderer"] as? JsonObject ?: return@walk
        if ((row["playlistItemData"] as? JsonObject)?.text("videoId") != songId) return@walk
        row["menu"]?.walk { item ->
            val action = item["menuServiceItemRenderer"] as? JsonObject ?: return@walk
            if ((action["icon"] as? JsonObject)?.text("iconType") != "REMOVE_FROM_HISTORY") return@walk
            action.firstString("feedbackToken")?.let { tokens += it }
        }
    }
    return tokens.toList()
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun JsonElement.firstString(key: String): String? =
    when (this) {
        is JsonObject -> text(key) ?: values.firstNotNullOfOrNull { it.firstString(key) }
        is JsonArray -> firstNotNullOfOrNull { it.firstString(key) }
        else -> null
    }
