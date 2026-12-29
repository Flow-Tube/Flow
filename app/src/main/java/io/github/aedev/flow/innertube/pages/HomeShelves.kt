package io.github.aedev.flow.innertube.pages

import io.github.aedev.flow.innertube.models.BrowseEndpoint
import io.github.aedev.flow.innertube.models.GridRenderer
import io.github.aedev.flow.innertube.models.MusicCardShelfRenderer
import io.github.aedev.flow.innertube.models.MusicCarouselShelfRenderer
import io.github.aedev.flow.innertube.models.MusicShelfRenderer
import io.github.aedev.flow.innertube.models.SectionListRenderer
import io.github.aedev.flow.innertube.models.YTItem

/**
 * One shelf of a YouTube Music home page. A carousel is read on every page; a [complete] page, the signed-in
 * account's own home, also keeps its list shelves, grids and card shelves, which other pages are read without.
 */
internal fun SectionListRenderer.Content.toHomeSection(
    chipPage: Boolean = false,
    complete: Boolean = false,
): HomePage.Section? {
    musicCarouselShelfRenderer?.let { return HomePage.Section.fromMusicCarouselShelfRenderer(it, chipPage, complete) }
    if (!complete) return null
    return musicShelfRenderer?.let(::listShelf)
        ?: gridRenderer?.let(::gridShelf)
        ?: musicCardShelfRenderer?.let(::cardShelf)
}

private fun listShelf(renderer: MusicShelfRenderer): HomePage.Section? =
    section(
        title =
            renderer.title
                ?.runs
                ?.firstOrNull()
                ?.text,
        endpoint = renderer.bottomEndpoint?.browseEndpoint,
        items =
            renderer.contents.orEmpty().mapNotNull { content ->
                content.musicResponsiveListItemRenderer?.let(RelatedPage::fromMusicResponsiveListItemRenderer)
            },
    )

private fun gridShelf(renderer: GridRenderer): HomePage.Section? =
    section(
        title =
            renderer.header
                ?.gridHeaderRenderer
                ?.title
                ?.runs
                ?.firstOrNull()
                ?.text,
        endpoint = null,
        items =
            renderer.items.mapNotNull { item ->
                item.musicTwoRowItemRenderer?.let { twoRow ->
                    HomePage.Section.fromChipPageContent(MusicCarouselShelfRenderer.Content(twoRow, null, null, null), complete = true)
                }
            },
    )

private fun cardShelf(renderer: MusicCardShelfRenderer): HomePage.Section? =
    section(
        title =
            renderer.header
                ?.musicCardShelfHeaderBasicRenderer
                ?.title
                ?.runs
                ?.firstOrNull()
                ?.text
                ?: renderer.title.runs
                    ?.firstOrNull()
                    ?.text,
        endpoint = null,
        items =
            renderer.contents.orEmpty().mapNotNull { content ->
                content.musicResponsiveListItemRenderer?.let(RelatedPage::fromMusicResponsiveListItemRenderer)
            },
    )

private fun section(
    title: String?,
    endpoint: BrowseEndpoint?,
    items: List<YTItem>,
): HomePage.Section? {
    if (title.isNullOrBlank() || items.isEmpty()) return null
    return HomePage.Section(title = title, label = null, thumbnail = null, endpoint = endpoint, items = items)
}
