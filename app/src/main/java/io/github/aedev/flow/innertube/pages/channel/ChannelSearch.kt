package io.github.aedev.flow.innertube.pages.channel

import android.util.Log
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.parseYouTubeViewCount
import io.github.aedev.flow.innertube.pages.renderer.ContentSignals
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import io.github.aedev.flow.innertube.pages.renderer.FeedItemOwner
import io.github.aedev.flow.innertube.pages.renderer.forEachObject
import io.github.aedev.flow.innertube.pages.renderer.toFeedItem
import io.github.aedev.flow.innertube.pages.stringOrNull
import io.github.aedev.flow.utils.avatarImageIdentityKey
import io.github.aedev.flow.utils.relativedate.RelativeUploadDateParser
import kotlinx.serialization.json.JsonElement
import io.github.aedev.flow.innertube.models.response.ChannelSearchResponse.Contents.TwoColumnBrowseResultsRenderer.Tab as SearchTab

internal const val CHANNEL_SEARCH_FALLBACK_LANGUAGE = "en"

/**
 * YouTube answers some channel searches with nothing in one language and finds them in English
 * (#2057: "xlov" on a channel has no videos with `hl=es`, 28 with `hl=en`, youtube.com included).
 * So an empty answer in any other language is asked once more in English.
 */
internal fun shouldSearchChannelInEnglish(
    videoCount: Int,
    hl: String,
): Boolean = videoCount == 0 && hl.substringBefore('-').lowercase() != CHANNEL_SEARCH_FALLBACK_LANGUAGE

internal fun parseChannelSearchResponse(
    response: io.github.aedev.flow.innertube.models.response.ChannelSearchResponse,
    element: JsonElement,
    channelId: String,
    channelName: String,
    channelThumbnailUrl: String,
): YouTube.ChannelVideoSearchResult {
    val tabs =
        response.contents
            ?.twoColumnBrowseResultsRenderer
            ?.tabs
            .orEmpty()
    Log.d("ChannelSearch", "tabs=${tabs.size}")
    tabs.forEachIndexed { i, tab ->
        val url =
            tab.tabRenderer
                ?.endpoint
                ?.commandMetadata
                ?.webCommandMetadata
                ?.url
        Log.d(
            "ChannelSearch",
            "tab[$i]: url=$url, selected=${tab.tabRenderer?.selected}, " +
                "hasSection=${tab.tabRenderer?.content?.sectionListRenderer != null}, " +
                "hasRichGrid=${tab.tabRenderer?.content?.richGridRenderer != null}, " +
                "isExpandable=${tab.expandableTabRenderer != null}",
        )
    }

    val (selectedTabIndex, tabContent) = selectSearchTab(tabs)

    Log.d(
        "ChannelSearch",
        "tabContent=${tabContent != null}, " +
            "hasSection=${tabContent?.sectionListRenderer != null}, " +
            "hasRichGrid=${tabContent?.richGridRenderer != null}",
    )

    val videos = mutableListOf<io.github.aedev.flow.data.model.Video>()
    var continuation: String? = null
    val membersOnlyLabels = element.membersOnlyLabels()

    tabContent?.richGridRenderer?.contents?.forEach { richItem ->
        richItem.richItemRenderer
            ?.content
            ?.videoRenderer
            ?.let { parseVideoRenderer(it, channelId, channelName, channelThumbnailUrl, membersOnlyLabels) }
            ?.let { videos.add(it) }
        richItem.continuationItemRenderer
            ?.continuationEndpoint
            ?.continuationCommand
            ?.token
            ?.let { continuation = it }
    }

    if (videos.isEmpty()) {
        val sectionContents = tabContent?.sectionListRenderer?.contents.orEmpty()
        sectionContents
            .mapNotNull { it.itemSectionRenderer?.contents }
            .flatten()
            .mapNotNull { it.videoRenderer }
            .mapNotNull { parseVideoRenderer(it, channelId, channelName, channelThumbnailUrl, membersOnlyLabels) }
            .forEach { videos.add(it) }
        if (continuation == null) {
            continuation =
                sectionContents
                    .mapNotNull { it.continuationItemRenderer }
                    .firstOrNull()
                    ?.continuationEndpoint
                    ?.continuationCommand
                    ?.token
        }
    }

    val owner = FeedItemOwner(id = channelId, name = channelName, avatarUrl = channelThumbnailUrl)
    val playlists = parseSearchTabPlaylists(element, selectedTabIndex, owner)

    Log.d("ChannelSearch", "videos=${videos.size}, playlists=${playlists.size}, hasContinuation=${continuation != null}")
    return YouTube.ChannelVideoSearchResult(
        videos = videos,
        continuation = continuation,
        playlists = playlists,
    )
}

private fun selectSearchTab(tabs: List<SearchTab>): Pair<Int, SearchTab.TabRenderer.Content?> {
    val searchSelectedIdx =
        tabs.indexOfFirst {
            it.tabRenderer?.selected == true && it.tabRenderer.endpoint
                ?.commandMetadata
                ?.webCommandMetadata
                ?.url
                ?.contains("/search") == true
        }
    if (searchSelectedIdx >= 0) return searchSelectedIdx to tabs[searchSelectedIdx].tabRenderer?.content

    val expandableIdx = tabs.indexOfFirst { it.expandableTabRenderer?.content != null }
    if (expandableIdx >= 0) return expandableIdx to tabs[expandableIdx].expandableTabRenderer?.content

    val selectedIdx = tabs.indexOfFirst { it.tabRenderer?.selected == true }
    if (selectedIdx >= 0) return selectedIdx to tabs[selectedIdx].tabRenderer?.content

    return -1 to null
}

private fun parseSearchTabPlaylists(
    element: JsonElement,
    selectedTabIndex: Int,
    owner: FeedItemOwner,
): List<FeedItem.PlaylistItem> {
    if (selectedTabIndex < 0) return emptyList()
    val tabJson =
        element
            .objectOrNull()
            ?.get("contents")
            .objectOrNull()
            ?.get("twoColumnBrowseResultsRenderer")
            .objectOrNull()
            ?.get("tabs")
            .arrayOrNull()
            ?.getOrNull(selectedTabIndex)
            .objectOrNull()
            ?: return emptyList()
    val selectedTabContent =
        (tabJson["tabRenderer"] ?: tabJson["expandableTabRenderer"])
            .objectOrNull()
            ?.get("content")
            ?: return emptyList()

    val results = mutableListOf<FeedItem.PlaylistItem>()

    selectedTabContent
        .objectOrNull()
        ?.get("richGridRenderer")
        .objectOrNull()
        ?.get("contents")
        .arrayOrNull()
        .orEmpty()
        .forEach { richItemJson ->
            val item = richItemJson.toFeedItem(owner)
            if (item is FeedItem.PlaylistItem) results.add(item)
        }

    selectedTabContent
        .objectOrNull()
        ?.get("sectionListRenderer")
        .objectOrNull()
        ?.get("contents")
        .arrayOrNull()
        .orEmpty()
        .forEach { sectionJson ->
            sectionJson
                .objectOrNull()
                ?.get("itemSectionRenderer")
                .objectOrNull()
                ?.get("contents")
                .arrayOrNull()
                .orEmpty()
                .forEach { itemJson ->
                    val item = itemJson.toFeedItem(owner)
                    if (item is FeedItem.PlaylistItem) results.add(item)
                }
        }

    return results.distinctBy { it.playlist.id }
}

private fun parseVideoRenderer(
    r: io.github.aedev.flow.innertube.models.response.ChannelSearchResponse.VideoRenderer,
    channelId: String,
    channelName: String,
    channelThumbnailUrl: String,
    membersOnlyLabels: Map<String, String>,
): io.github.aedev.flow.data.model.Video? {
    val videoId = r.videoId ?: return null
    val title =
        r.title
            ?.runs
            ?.joinToString("") { it.text ?: "" }
            ?.takeIf { it.isNotBlank() } ?: return null
    val thumbnail =
        r.thumbnail
            ?.thumbnails
            ?.maxByOrNull { it.width ?: 0 }
            ?.url
            ?: "https://i.ytimg.com/vi/$videoId/hq720.jpg"
    val duration = parseLengthText(r.lengthText?.simpleText)
    val viewCount = parseYouTubeViewCount(r.viewCountText?.simpleText)
    val avatarUrls = r.channelAvatarUrls(channelThumbnailUrl)
    val uploadText = r.publishedTimeText?.simpleText.orEmpty()
    return io.github.aedev.flow.data.model.Video(
        id = videoId,
        title = title,
        channelName = channelName,
        channelId = channelId,
        thumbnailUrl = thumbnail,
        duration = duration,
        viewCount = viewCount,
        uploadDate = uploadText,
        timestamp = RelativeUploadDateParser.parse(uploadText, YouTube.locale.hl) ?: 0L,
        channelThumbnailUrl = avatarUrls.firstOrNull().orEmpty(),
        channelThumbnailUrls = avatarUrls,
        membersOnlyText = membersOnlyLabels[videoId],
    )
}

/** The typed renderer has no badges, so the members-only label is read from the raw response, by video id. */
private fun JsonElement.membersOnlyLabels(): Map<String, String> {
    val labels = HashMap<String, String>()
    forEachObject { node ->
        val renderer = node["videoRenderer"].objectOrNull() ?: return@forEachObject
        val videoId = renderer["videoId"].stringOrNull() ?: return@forEachObject
        ContentSignals.of(renderer).membersOnlyLabel?.let { labels[videoId] = it }
    }
    return labels
}

private fun io.github.aedev.flow.innertube.models.response.ChannelSearchResponse.VideoRenderer.channelAvatarUrls(
    fallback: String,
): List<String> {
    val supported = channelThumbnailSupportedRenderers
    val stackAvatars =
        listOfNotNull(
            avatarStackViewModel,
            supported?.avatarStackViewModel,
            supported?.channelThumbnailWithLinkRenderer?.avatarStack?.avatarStackViewModel,
        ).flatMap { stack ->
            stack.avatars.orEmpty().mapNotNull { avatar ->
                avatar.avatarViewModel
                    ?.image
                    ?.sources
                    ?.maxByOrNull { maxOf(it.width ?: 0, it.height ?: 0) }
                    ?.url
            }
        }
    val linkedAvatar =
        supported
            ?.channelThumbnailWithLinkRenderer
            ?.thumbnail
            ?.thumbnails
            ?.maxByOrNull { maxOf(it.width ?: 0, it.height ?: 0) }
            ?.url

    return (stackAvatars + linkedAvatar + fallback)
        .filter { !it.isNullOrBlank() }
        .distinctBy { it.avatarImageIdentityKey() }
        .take(2)
        .filterNotNull()
}

internal fun parseLengthText(text: String?): Int {
    if (text.isNullOrBlank()) return 0
    val parts = text.split(":").map { it.trim().toIntOrNull() ?: 0 }
    return when (parts.size) {
        3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
        2 -> parts[0] * 60 + parts[1]
        else -> 0
    }
}
