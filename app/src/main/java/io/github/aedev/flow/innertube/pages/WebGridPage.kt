package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.toFeedItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** One page of a main-site rich grid (a browse feed such as a channel's videos), and the token for the next. */
data class WebGridPage(
    val items: List<FeedItem>,
    val continuation: String?,
    /** The site answered as to nobody, whoever the request named. */
    val loggedOut: Boolean = false,
)

/** Reads a first page (`richGridRenderer` in a tab) or a continuation (`appendContinuationItemsAction`). */
internal fun JsonElement.toWebGridPage(): WebGridPage {
    val entries = gridEntries().flatMap { it.sectionContents() ?: listOf(it) }
    val items = mutableListOf<FeedItem>()
    var continuation: String? = null
    for (entry in entries) {
        val node = entry.objectOrNull() ?: continue
        node.gridContinuationToken()?.let {
            continuation = it
            continue
        }
        val shelf =
            node["richSectionRenderer"]
                .objectOrNull()
                ?.get("content")
                .objectOrNull()
                ?.let { it["richShelfRenderer"] ?: it["reelShelfRenderer"] }
                .objectOrNull()
                ?: node["reelShelfRenderer"].objectOrNull()
        if (shelf != null) {
            (shelf["contents"] ?: shelf["items"]).arrayOrNull().orEmpty().mapNotNullTo(items) { it.toFeedItem(FeedItemOwner()) }
            continue
        }
        node.toFeedItem(FeedItemOwner())?.let(items::add)
    }
    val loggedOut =
        objectOrNull()
            ?.get("responseContext")
            .objectOrNull()
            ?.get("mainAppWebResponseContext")
            .objectOrNull()
            ?.get("loggedOut")
            ?.let { (it as? JsonPrimitive)?.content == "true" } == true
    return WebGridPage(items, continuation, loggedOut)
}

private fun JsonElement.gridEntries(): List<JsonElement> {
    val root = objectOrNull() ?: return emptyList()
    root["onResponseReceivedActions"].arrayOrNull()?.let { actions ->
        val appended =
            actions.flatMap { action ->
                val obj = action.objectOrNull()
                (obj?.get("appendContinuationItemsAction") ?: obj?.get("reloadContinuationItemsCommand"))
                    .objectOrNull()
                    ?.get("continuationItems")
                    .arrayOrNull()
                    .orEmpty()
            }
        if (appended.isNotEmpty()) return appended
    }
    val tabs =
        root["contents"]
            .objectOrNull()
            ?.get("twoColumnBrowseResultsRenderer")
            .objectOrNull()
            ?.get("tabs")
            .arrayOrNull()
            .orEmpty()
    return tabs.firstNotNullOfOrNull { tab ->
        tab
            .objectOrNull()
            ?.get("tabRenderer")
            .objectOrNull()
            ?.get("content")
            .objectOrNull()
            ?.let { content ->
                content["richGridRenderer"].objectOrNull()?.get("contents")
                    ?: content["sectionListRenderer"].objectOrNull()?.get("contents")
            } as? JsonArray
    } ?: emptyList()
}

/** An `itemSectionRenderer`'s own entries: a section-list feed such as history groups its items by day this way. */
private fun JsonElement.sectionContents(): List<JsonElement>? =
    objectOrNull()
        ?.get("itemSectionRenderer")
        .objectOrNull()
        ?.get("contents")
        .arrayOrNull()

private fun JsonObject.gridContinuationToken(): String? =
    this["continuationItemRenderer"]
        .objectOrNull()
        ?.get("continuationEndpoint")
        .objectOrNull()
        ?.get("continuationCommand")
        .objectOrNull()
        ?.get("token")
        .stringOrNull()
