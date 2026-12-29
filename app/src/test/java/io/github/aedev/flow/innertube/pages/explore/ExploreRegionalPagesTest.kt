package io.github.aedev.flow.innertube.pages.explore

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.pages.channel.ChannelTabKind
import io.github.aedev.flow.innertube.pages.channel.toChannelTabContent
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.serialization.json.Json
import org.junit.Test

/** The shapes Podcasts, Courses and Originals arrived in on 2026-12-15, cut down to what the parser reads. */
class ExploreRegionalPagesTest {
    private fun page(content: String) =
        Json.parseToJsonElement(
            """{"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"selected":true,"content":$content}}]}}}""",
        )

    private fun lockup(
        id: String,
        type: String,
    ) = """{"lockupViewModel":{"contentId":"$id","contentType":"LOCKUP_CONTENT_TYPE_$type",
        "metadata":{"lockupMetadataViewModel":{"title":{"content":"$id"}}}}}"""

    private fun rich(item: String) = """{"richItemRenderer":{"content":$item}}"""

    @Test
    fun `a podcast shelf reads its shows and where it leads`() {
        val shelf =
            page(
                """{"richGridRenderer":{"contents":[{"richSectionRenderer":{"content":{"richShelfRenderer":{
                "title":{"runs":[{"text":"Popular podcasts"}]},
                "endpoint":{"browseEndpoint":{"browseId":"FEpodcasts_destination","params":"qgcCCAI%3D"}},
                "contents":[${rich(lockup("PLshow", "PODCAST"))}]}}}}]}}""",
            ).exploreShelves().single()

        assertThat(shelf.title).isEqualTo("Popular podcasts")
        assertThat(shelf.moreParams).isEqualTo("qgcCCAI%3D")
        assertThat(shelf.morePlaylistId).isNull()
        assertThat((shelf.items.single() as FeedItem.PlaylistItem).playlist.id).isEqualTo("PLshow")
    }

    @Test
    fun `the see-all grid of podcasts reads as shows`() {
        val items =
            page("""{"richGridRenderer":{"contents":[${rich(lockup("PLa", "PODCAST"))},${rich(lockup("PLb", "PODCAST"))}]}}""")
                .toChannelTabContent(ChannelTabKind.Videos)
                .items

        assertThat(items.map { (it as FeedItem.PlaylistItem).playlist.id }).containsExactly("PLa", "PLb").inOrder()
    }

    @Test
    fun `an Originals shelf opens the playlist it is made from`() {
        val shelf =
            page(
                """{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[{"shelfRenderer":{
                "title":{"runs":[{"text":"Life Out Loud"}]},
                "endpoint":{"browseEndpoint":{"browseId":"VLPLlife"}},
                "content":{"horizontalListRenderer":{"items":[${lockup("abcdefghijk", "VIDEO")}]}}}}]}}]}}""",
            ).exploreShelves().single()

        assertThat(shelf.morePlaylistId).isEqualTo("PLlife")
        assertThat((shelf.items.single() as FeedItem.VideoItem).video.id).isEqualTo("abcdefghijk")
    }

    @Test
    fun `a country without the page gets no shelves`() {
        val response = Json.parseToJsonElement("""{"responseContext":{},"trackingParams":"x"}""")

        assertThat(response.exploreShelves().toList()).isEmpty()
        assertThat(response.toExploreDestinationShell().tabs).isEmpty()
    }
}
