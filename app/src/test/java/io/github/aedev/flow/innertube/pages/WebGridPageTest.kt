package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.innertube.pages.renderer.FeedItem
import kotlinx.serialization.json.Json
import org.junit.Test

class WebGridPageTest {
    private fun video(id: String) =
        """{"richItemRenderer":{"content":{"videoRenderer":{"videoId":"$id","title":{"runs":[{"text":"Video $id"}]},
        "lengthText":{"simpleText":"4:05"},"ownerText":{"runs":[{"text":"Chan","navigationEndpoint":{"browseEndpoint":{"browseId":"UCchan"}}}]}}}}}"""

    private val continuationItem =
        """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT-1"}}}}"""

    @Test
    fun `a first page reads the grid, its shelves and the next token`() {
        val json =
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{"contents":[
              ${video("aaaaaaaaaaa")},
              {"richSectionRenderer":{"content":{"richShelfRenderer":{"contents":[${video("bbbbbbbbbbb")}]}}}},
              $continuationItem
            ]}}}}]}}}
            """.trimIndent()

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(
            page.items.filterIsInstance<FeedItem.VideoItem>().map { it.video.id },
        ).containsExactly("aaaaaaaaaaa", "bbbbbbbbbbb").inOrder()
        assertThat(page.continuation).isEqualTo("NEXT-1")
        assertThat(page.loggedOut).isFalse()
    }

    @Test
    fun `a continuation page reads the appended items`() {
        val json =
            """
            {"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[${video("ccccccccccc")}]}}]}
            """.trimIndent()

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(page.items.map { (it as FeedItem.VideoItem).video.id }).containsExactly("ccccccccccc")
        assertThat(page.continuation).isNull()
    }

    @Test
    fun `an answer for nobody is marked logged out`() {
        val json = """{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}"""

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(page.loggedOut).isTrue()
        assertThat(page.items).isEmpty()
    }
}
