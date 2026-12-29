package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.session.Identity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/** A channel the signed-in Google account can act as, without signing in again. */
data class ChannelChoice(
    val name: String,
    val handle: String?,
    val avatarUrl: String?,
    val isSelected: Boolean,
    val identity: Identity,
)

/**
 * The channels `account/accounts_list` offers. Only those that switch by identity are kept: an entry with no
 * datasync token belongs to another Google account and needs its own sign-in.
 */
internal fun parseChannelSwitcher(response: JsonObject): List<ChannelChoice> =
    buildList { response.collectAccountItems(this) }
        .mapNotNull { item ->
            val tokens =
                (item.path("serviceEndpoint", "selectActiveIdentityEndpoint", "supportedTokens") as? JsonArray)
                    .orEmpty()
                    .filterIsInstance<JsonObject>()
            val dataSyncId = tokens.firstNotNullOfOrNull { it.string("datasyncIdToken", "datasyncIdToken") } ?: return@mapNotNull null
            ChannelChoice(
                name = item.text("accountName") ?: return@mapNotNull null,
                handle = item.text("channelHandle"),
                avatarUrl =
                    (item.path("accountPhoto", "thumbnails") as? JsonArray)
                        ?.lastOrNull()
                        ?.let { (it as? JsonObject)?.string("url") },
                isSelected = (item["isSelected"] as? JsonPrimitive)?.booleanOrNull == true,
                identity = Identity(dataSyncId = dataSyncId, pageId = tokens.firstNotNullOfOrNull { it.string("pageIdToken", "pageId") }),
            )
        }.distinctBy { it.identity.dataSyncId }

private fun JsonElement.collectAccountItems(into: MutableList<JsonObject>) {
    when (this) {
        is JsonObject -> {
            entries.forEach { (key, value) ->
                if ((key == "accountItem" || key == "accountItemRenderer") && value is JsonObject) {
                    into += value
                } else {
                    value.collectAccountItems(into)
                }
            }
        }

        is JsonArray -> {
            forEach { it.collectAccountItems(into) }
        }

        else -> {
            Unit
        }
    }
}

private fun JsonObject.text(key: String): String? {
    val value = this[key] as? JsonObject ?: return null
    (value["simpleText"] as? JsonPrimitive)?.contentOrNull?.let { return it.ifBlank { null } }
    return (value["runs"] as? JsonArray)
        ?.joinToString("") { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull.orEmpty() }
        ?.ifBlank { null }
}

private fun JsonObject.string(vararg keys: String): String? = (path(*keys) as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

private fun JsonElement.path(vararg keys: String): JsonElement? =
    keys.fold(this as JsonElement?) { node, key -> (node as? JsonObject)?.get(key) }
