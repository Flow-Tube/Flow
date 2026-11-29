package io.github.aedev.flow.ui.screens.channel

import io.github.aedev.flow.innertube.pages.renderer.FeedShelf

/**
 * Where a Home shelf's chevron leads. Most shelves carry a `moreParams` that maps to no tab the app
 * shows, so the chevron is drawn only when this resolves — a chevron that does nothing reads as broken.
 */
internal sealed interface SectionTarget {
    data class Playlist(
        val playlistId: String,
    ) : SectionTarget

    data class Tab(
        val index: Int,
    ) : SectionTarget
}

internal fun sectionTarget(
    section: FeedShelf,
    tabs: List<ChannelScreenTab>,
): SectionTarget? {
    section.morePlaylistId?.let { return SectionTarget.Playlist(it) }
    val params = section.moreParams ?: return null
    val index = tabs.indexOfFirst { it.params == params }
    return if (index >= 0) SectionTarget.Tab(index) else null
}
