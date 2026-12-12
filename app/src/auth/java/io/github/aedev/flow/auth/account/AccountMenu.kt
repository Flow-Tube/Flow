package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.session.AccountDisplay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The signed-in account as `account/account_menu` names it, or null when the response has no active account. */
internal fun parseAccountMenu(response: JsonObject): AccountDisplay? {
    val popup = response.path("actions", 0, "openPopupAction", "popup", "multiPageMenuRenderer") as? JsonObject ?: return null
    val header = popup.path("header", "activeAccountHeaderRenderer") as? JsonObject ?: return null
    val name = header.runsText("accountName") ?: return null
    return AccountDisplay(
        name = name,
        handle = header.runsText("channelHandle"),
        email = header.runsText("email"),
        avatarUrl =
            (header.path("accountPhoto", "thumbnails") as? JsonArray)
                ?.lastOrNull()
                ?.let { (it as? JsonObject)?.get("url") as? JsonPrimitive }
                ?.contentOrNull,
        channelId = popup.ownChannelLink(),
    )
}

/**
 * The menu's "Your channel" link, the one entry that opens a `UC…` channel; an account without a channel has "Create a
 * channel" there instead, which opens none.
 */
private fun JsonElement.ownChannelLink(): String? =
    when (this) {
        is JsonObject -> {
            ((path("browseEndpoint", "browseId") as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("UC") })
                ?: values.firstNotNullOfOrNull { it.ownChannelLink() }
        }

        is JsonArray -> {
            firstNotNullOfOrNull { it.ownChannelLink() }
        }

        else -> {
            null
        }
    }

private fun JsonObject.runsText(key: String): String? {
    val value = this[key] as? JsonObject ?: return null
    (value["simpleText"] as? JsonPrimitive)?.contentOrNull?.let { return it }
    return (value["runs"] as? JsonArray)
        ?.joinToString("") { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty() }
        ?.ifBlank { null }
}

private fun JsonElement.path(vararg keys: Any): JsonElement? =
    keys.fold(this as JsonElement?) { node, key ->
        when (key) {
            is Int -> (node as? JsonArray)?.getOrNull(key)
            else -> (node as? JsonObject)?.get(key as String)
        }
    }
