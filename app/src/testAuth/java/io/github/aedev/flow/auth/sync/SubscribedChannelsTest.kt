package io.github.aedev.flow.auth.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class SubscribedChannelsTest {
    private fun channel(
        id: String,
        name: String,
    ) = """{"channelRenderer":{"channelId":"$id","title":{"simpleText":"$name"},
        "thumbnail":{"thumbnails":[{"url":"https://yt3.example/$id"}]}}}"""

    @Test
    fun `reads every channel row and the next token wherever they sit`() {
        val json =
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
              {"itemSectionRenderer":{"contents":[{"shelfRenderer":{"content":{"expandedShelfContentsRenderer":{"items":[
                ${channel("UCaaa", "First")}, ${channel("UCbbb", "Second")}
              ]}}}}]}},
              {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"MORE"}}}}
            ]}}}}]}}}
            """.trimIndent()

        val page = subscribedChannels(Json.parseToJsonElement(json).jsonObject)

        assertThat(page.channels.map { it.id to it.name }).containsExactly("UCaaa" to "First", "UCbbb" to "Second").inOrder()
        assertThat(page.continuation).isEqualTo("MORE")
    }

    @Test
    fun `the last page has no token`() {
        val json = """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[${channel(
            "UCccc",
            "Third",
        )}]}}]}"""

        val page = subscribedChannels(Json.parseToJsonElement(json).jsonObject)

        assertThat(page.channels.map { it.id }).containsExactly("UCccc")
        assertThat(page.continuation).isNull()
    }
}
