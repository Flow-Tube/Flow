package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** YouTube's three bell settings, named by the icon each one shows. Flow's bell is on for [ALL] and off for the rest. */
@Serializable
internal enum class BellSetting(
    val icon: String,
) {
    ALL("NOTIFICATIONS_ACTIVE"),
    PERSONALIZED("NOTIFICATIONS_NONE"),
    NONE("NOTIFICATIONS_OFF"),
}

/** One channel's bell on the account, with the token YouTube takes to change it to each setting. */
internal class AccountBell(
    val setting: BellSetting,
    val tokens: Map<BellSetting, String>,
)

internal class BellSyncPlan(
    /** Flow's bells to set to what they were changed to in YouTube's apps. */
    val set: Map<String, Boolean>,
    /** Bells changed in Flow that the account still lacks. */
    val send: Map<String, Boolean>,
)

/**
 * Compares the bells read from the [account] with [local], Flow's own, and [record], the last read. The first time, the
 * two are put together: a bell on for all uploads on the account is turned on in Flow, and one on in Flow is sent to
 * the account, so no side loses a bell. After it only a change moves: a bell changed on the account is changed in Flow,
 * and one changed in Flow is the newer choice until the account has it. [settling] are bells sent so lately that a read
 * may be older.
 */
internal fun planBellSync(
    account: Map<String, Boolean>,
    local: Map<String, Boolean>,
    record: SubscriptionSyncRecord?,
    settling: Set<String>,
): BellSyncPlan {
    val pending = record?.pendingBells.orEmpty()
    val waiting = pending.filter { (id, on) -> account[id] != null && account[id] != on }
    val before = record?.bells?.takeIf { record.bellsAdopted }
    if (before == null) {
        val set = account.filter { (id, on) -> on && id !in pending && id !in settling && local[id] == false }
        val send = local.filter { (id, on) -> on && id !in pending && account[id] == false }
        return BellSyncPlan(set = set, send = waiting + send)
    }
    val set =
        account.filter { (id, on) ->
            id !in pending && id !in settling && before[id] != on && local[id] != null && local[id] != on
        }
    return BellSyncPlan(set = set, send = waiting)
}

/** The bell in a channel row of the subscriptions page, null when the row has none. */
internal fun accountBell(renderer: JsonElement): AccountBell? {
    val button =
        renderer
            .objectOrNull()
            ?.get("subscribeButton")
            .objectOrNull()
            ?.get("subscribeButtonRenderer")
            .objectOrNull()
            ?.get("notificationPreferenceButton")
            .objectOrNull()
            ?.get("subscriptionNotificationToggleButtonRenderer")
            .objectOrNull() ?: return null
    val current = (button["currentStateId"] as? JsonPrimitive)?.intOrNull
    val icon =
        button["states"]
            .arrayOrNull()
            .orEmpty()
            .mapNotNull { it.objectOrNull() }
            .firstOrNull { (it["stateId"] as? JsonPrimitive)?.intOrNull == current }
            ?.get("state")
            .objectOrNull()
            ?.get("buttonRenderer")
            .objectOrNull()
            ?.iconType()
    val setting = BellSetting.entries.firstOrNull { it.icon == icon } ?: return null
    val tokens = HashMap<BellSetting, String>()

    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val item = node["menuServiceItemRenderer"].objectOrNull()
                val choice = BellSetting.entries.firstOrNull { it.icon == item?.iconType() }
                val token =
                    item
                        ?.get("serviceEndpoint")
                        .objectOrNull()
                        ?.get("modifyChannelNotificationPreferenceEndpoint")
                        .objectOrNull()
                        ?.get("params")
                        .stringOrNull()
                if (choice != null && token != null) tokens[choice] = token
                node.values.forEach(::visit)
            }

            is JsonArray -> {
                node.forEach(::visit)
            }

            else -> {}
        }
    }
    button["command"]?.let(::visit)
    return AccountBell(setting, tokens)
}

private fun JsonObject.iconType(): String? = this["icon"].objectOrNull()?.get("iconType").stringOrNull()
