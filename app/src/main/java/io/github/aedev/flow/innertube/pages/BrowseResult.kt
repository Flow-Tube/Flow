package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.BrowseEndpoint
import io.github.aedev.flow.innertube.models.MusicTwoRowItemRenderer
import io.github.aedev.flow.innertube.models.SectionListRenderer
import io.github.aedev.flow.innertube.models.YTItem
import io.github.aedev.flow.innertube.models.filterExplicit
import io.github.aedev.flow.innertube.models.filterVideoSongs

data class BrowseResult(
    val title: String?,
    val items: List<Item>,
) {
    data class Item(
        val title: String?,
        val items: List<YTItem>,
        val moreEndpoint: BrowseEndpoint? = null,
    ) {
        companion object {
            fun from(content: SectionListRenderer.Content): Item? {
                content.gridRenderer?.let { grid ->
                    return Item(
                        title =
                            grid.header
                                ?.gridHeaderRenderer
                                ?.title
                                ?.runs
                                ?.firstOrNull()
                                ?.text,
                        items = grid.items.mapNotNull { it.musicTwoRowItemRenderer?.let(::card) },
                    )
                }
                val shelf = content.musicCarouselShelfRenderer ?: return null
                val header = shelf.header?.musicCarouselShelfBasicHeaderRenderer
                return Item(
                    title =
                        header
                            ?.title
                            ?.runs
                            ?.firstOrNull()
                            ?.text,
                    items =
                        shelf.contents.mapNotNull { item ->
                            item.musicResponsiveListItemRenderer?.let(RelatedPage::fromMusicResponsiveListItemRenderer)
                                ?: item.musicTwoRowItemRenderer?.let(::card)
                        },
                    moreEndpoint =
                        header
                            ?.moreContentButton
                            ?.buttonRenderer
                            ?.navigationEndpoint
                            ?.browseEndpoint,
                )
            }

            private fun card(renderer: MusicTwoRowItemRenderer): YTItem? =
                if (renderer.isSong) {
                    HomePage.Section.fromMusicTwoRowItemRenderer(renderer)
                } else {
                    RelatedPage.fromMusicTwoRowItemRenderer(renderer)
                }
        }
    }

    fun filterExplicit(enabled: Boolean = true) =
        if (enabled) {
            copy(
                items =
                    items.mapNotNull {
                        it.copy(
                            items =
                                it.items
                                    .filterExplicit()
                                    .ifEmpty { return@mapNotNull null },
                        )
                    },
            )
        } else {
            this
        }

    fun filterVideoSongs(disableVideos: Boolean = false) =
        if (disableVideos) {
            copy(
                items =
                    items.mapNotNull {
                        it.copy(
                            items =
                                it.items
                                    .filterVideoSongs(true)
                                    .ifEmpty { return@mapNotNull null },
                        )
                    },
            )
        } else {
            this
        }
}
