package io.github.aedev.flow.auth.account

import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** What the signed-in account pays for, as far as YouTube Music's own menu shows it. */
enum class AccountPlan {
    FREE,
    PREMIUM,
}

/** What the menu said: [plan] is null when it names neither plan. */
internal class PlanReading(
    val plan: AccountPlan?,
)

/** The account's plan as its menu shows it now, or null when YouTube did not answer. */
internal suspend fun YouTubeAccounts.readPlan(): PlanReading? {
    val answer =
        call(
            "account/account_menu",
            JsonObject(emptyMap()),
            CallPurpose.PERSONAL,
            YouTubeClient.WEB_REMIX,
            YouTubeAccounts.MUSIC_HOST,
        )
    return (answer as? SignedResult.Ok)?.body?.let { PlanReading(parseAccountPlan(it)) }
}

/**
 * YouTube Music offers Premium in this menu only to an account without it, and lists paid memberships to one that has
 * something to manage. The offer decides: a menu with neither entry, or with one this does not know, says nothing.
 */
internal fun parseAccountPlan(menu: JsonObject): AccountPlan? {
    val entries = mutableListOf<MenuEntry>()
    collectEntries(menu, entries)
    return when {
        entries.any { OFFER_PATH in it.opens } -> AccountPlan.FREE
        entries.any { it.opens == OFFER_PAGE || it.icon == OFFER_ICON } -> null
        entries.any { it.opens == MEMBERSHIPS_PAGE || MEMBERSHIPS_PATH in it.opens || it.icon == MEMBERSHIPS_ICON } -> AccountPlan.PREMIUM
        else -> null
    }
}

private class MenuEntry(
    val opens: String,
    val icon: String?,
)

private fun collectEntries(
    node: JsonElement,
    into: MutableList<MenuEntry>,
) {
    when (node) {
        is JsonArray -> {
            node.forEach { collectEntries(it, into) }
        }

        is JsonObject -> {
            (node["compactLinkRenderer"] as? JsonObject)?.let { link ->
                val endpoint = link["navigationEndpoint"] as? JsonObject
                val url = (endpoint?.get("urlEndpoint") as? JsonObject)?.get("url").stringOrNull()
                val page = endpoint?.get("browseEndpoint") as? JsonObject
                val opens = url ?: page?.get("canonicalBaseUrl").stringOrNull() ?: page?.get("browseId").stringOrNull()
                into += MenuEntry(opens.orEmpty(), (link["icon"] as? JsonObject)?.get("iconType").stringOrNull())
            }
            node.values.forEach { collectEntries(it, into) }
        }

        else -> {
            Unit
        }
    }
}

private const val OFFER_PATH = "/music_premium"
private const val OFFER_PAGE = "SPunlimited"
private const val OFFER_ICON = "UNLIMITED"
private const val MEMBERSHIPS_PAGE = "SPmemberships"
private const val MEMBERSHIPS_PATH = "/paid_memberships"
private const val MEMBERSHIPS_ICON = "MONETIZATION_ON"
