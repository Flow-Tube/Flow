package io.github.aedev.flow.auth.library

import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** The buttons beside the account's history: whether it is [paused], and the tokens that change that or clear it. */
internal data class HistoryControls(
    val paused: Boolean,
    val toggleToken: String,
    val clearToken: String?,
)

/**
 * Reads them off the history page, by icon and target since their names come in the account's language. A history that
 * records offers "pause"; any other icon on that button means it is paused. Null on a page without the buttons.
 */
internal fun parseHistoryControls(body: JsonElement): HistoryControls? {
    val buttons =
        body
            .firstNode("browseFeedActionsRenderer")
            ?.get("contents")
            .arrayOrNull()
            .orEmpty()
            .mapNotNull { it.objectOrNull()?.get("buttonRenderer").objectOrNull() }
    val toggle = buttons.firstOrNull { it["targetId"].stringOrNull() == TOGGLE_TARGET } ?: return null
    return HistoryControls(
        paused = toggle.iconType() != RECORDING_ICON,
        toggleToken = toggle.firstString("feedbackToken") ?: return null,
        clearToken = buttons.firstOrNull { it.iconType() == CLEAR_ICON }?.firstString("feedbackToken"),
    )
}

private fun JsonObject.iconType(): String? = this["icon"].objectOrNull()?.get("iconType").stringOrNull()

private fun JsonElement.firstNode(key: String): JsonObject? =
    when (this) {
        is JsonObject -> this[key].objectOrNull() ?: values.firstNotNullOfOrNull { it.firstNode(key) }
        is JsonArray -> firstNotNullOfOrNull { it.firstNode(key) }
        else -> null
    }

private const val TOGGLE_TARGET = "history-watch-pause-resume-toggle"
private const val RECORDING_ICON = "PAUSE_OUTLINED"
private const val CLEAR_ICON = "DELETE"
