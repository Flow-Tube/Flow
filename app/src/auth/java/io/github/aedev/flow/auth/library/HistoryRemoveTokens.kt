package io.github.aedev.flow.auth.library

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

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

internal fun JsonElement.firstString(key: String): String? =
    when (this) {
        is JsonObject -> text(key) ?: values.firstNotNullOfOrNull { it.firstString(key) }
        is JsonArray -> firstNotNullOfOrNull { it.firstString(key) }
        else -> null
    }
