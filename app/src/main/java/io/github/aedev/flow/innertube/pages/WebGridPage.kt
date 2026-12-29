package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.largestImageUrl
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
    /** Beside each of [items], the title of the section it sat under, such as history's "Today"; empty when none had one. */
    val sections: List<String?> = emptyList(),
    /** The topics a first page offers above its grid besides the one shown, each opening its own feed by token. */
    val chips: List<WebChip> = emptyList(),
)

/** A topic chip of a main-site feed: its [token] is a continuation that answers with the topic's own feed. */
data class WebChip(
    val title: String,
    val token: String,
)

/** Reads a first page (`richGridRenderer` in a tab) or a continuation (`appendContinuationItemsAction`). */
internal fun JsonElement.toWebGridPage(): WebGridPage {
    val entries =
        gridEntries().flatMap { entry ->
            val title = entry.sectionTitle()
            (entry.sectionContents() ?: listOf(entry)).map { it to title }
        }
    val items = mutableListOf<FeedItem>()
    val sections = mutableListOf<String?>()
    var continuation: String? = null
    for ((entry, section) in entries) {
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
        val found =
            if (shelf != null) {
                (shelf["contents"] ?: shelf["items"]).arrayOrNull().orEmpty().mapNotNull { it.toGridItem() }
            } else {
                listOfNotNull(node.toGridItem())
            }
        items += found
        repeat(found.size) { sections += section }
    }
    val loggedOut =
        objectOrNull()
            ?.get("responseContext")
            .objectOrNull()
            ?.get("mainAppWebResponseContext")
            .objectOrNull()
            ?.get("loggedOut")
            ?.let { (it as? JsonPrimitive)?.content == "true" } == true
    return WebGridPage(items, continuation, loggedOut, sections.takeIf { titles -> titles.any { it != null } }.orEmpty(), gridChips())
}

/** A grid entry, with the channel picture its video lockup carries beside the title when the parser left none. */
private fun JsonElement.toGridItem(): FeedItem? {
    val item = toFeedItem(FeedItemOwner())
    if (item !is FeedItem.VideoItem || item.video.channelThumbnailUrl.isNotEmpty()) return item
    val avatar = lockupAvatarUrl() ?: return item
    return item.copy(video = item.video.copy(channelThumbnailUrl = avatar))
}

private fun JsonElement.lockupAvatarUrl(): String? =
    objectOrNull()
        ?.let { it["richItemRenderer"].objectOrNull()?.get("content").objectOrNull() ?: it }
        ?.get("lockupViewModel")
        .objectOrNull()
        ?.get("metadata")
        .objectOrNull()
        ?.get("lockupMetadataViewModel")
        .objectOrNull()
        ?.get("image")
        .objectOrNull()
        ?.get("decoratedAvatarViewModel")
        .objectOrNull()
        ?.get("avatar")
        .objectOrNull()
        ?.get("avatarViewModel")
        .objectOrNull()
        ?.get("image")
        .largestImageUrl()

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

private fun JsonElement.sectionTitle(): String? =
    objectOrNull()
        ?.get("itemSectionRenderer")
        .objectOrNull()
        ?.get("header")
        .objectOrNull()
        ?.get("itemSectionHeaderRenderer")
        .objectOrNull()
        ?.get("title")
        .youtubeText()
        ?.takeIf(String::isNotBlank)

private fun JsonObject.gridContinuationToken(): String? =
    this["continuationItemRenderer"]
        .objectOrNull()
        ?.get("continuationEndpoint")
        .objectOrNull()
        ?.get("continuationCommand")
        .objectOrNull()
        ?.get("token")
        .stringOrNull()

private fun JsonElement.gridChips(): List<WebChip> =
    objectOrNull()
        ?.get("contents")
        .objectOrNull()
        ?.get("twoColumnBrowseResultsRenderer")
        .objectOrNull()
        ?.get("tabs")
        .arrayOrNull()
        .orEmpty()
        .firstNotNullOfOrNull { tab ->
            tab
                .objectOrNull()
                ?.get("tabRenderer")
                .objectOrNull()
                ?.get("content")
                .objectOrNull()
                ?.get("richGridRenderer")
                .objectOrNull()
                ?.get("header")
                .objectOrNull()
                ?.get("feedFilterChipBarRenderer")
                .objectOrNull()
                ?.get("contents")
                .arrayOrNull()
        }.orEmpty()
        .mapNotNull { entry ->
            val chip = entry.objectOrNull()?.get("chipCloudChipRenderer").objectOrNull() ?: return@mapNotNull null
            if ((chip["isSelected"] as? JsonPrimitive)?.content == "true") return@mapNotNull null
            val token =
                chip["navigationEndpoint"]
                    .objectOrNull()
                    ?.get("continuationCommand")
                    .objectOrNull()
                    ?.get("token")
                    .stringOrNull() ?: return@mapNotNull null
            WebChip(chip["text"].youtubeText()?.takeIf(String::isNotBlank) ?: return@mapNotNull null, token)
        }
