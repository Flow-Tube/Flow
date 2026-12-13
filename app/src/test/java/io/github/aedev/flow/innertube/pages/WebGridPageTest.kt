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
    fun `a video lockup keeps the channel picture beside its title`() {
        val json =
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{"contents":[
              {"richItemRenderer":{"content":{"lockupViewModel":{"contentId":"ddddddddddd","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
                "metadata":{"lockupMetadataViewModel":{"title":{"content":"A video"},
                  "image":{"decoratedAvatarViewModel":{"avatar":{"avatarViewModel":{"image":{"sources":[
                    {"url":"https://yt3.ggpht.test/avatar=s68","width":68,"height":68}]}}}}},
                  "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[{"text":{"content":"Chan",
                    "commandRuns":[{"onTap":{"innertubeCommand":{"browseEndpoint":{"browseId":"UCchan"}}}}]}}]}]}}}}}}}}
            ]}}}}]}}}
            """.trimIndent()

        val video =
            (
                Json
                    .parseToJsonElement(json)
                    .toWebGridPage()
                    .items
                    .single() as FeedItem.VideoItem
            ).video

        assertThat(video.channelId).isEqualTo("UCchan")
        assertThat(video.channelThumbnailUrl).contains("yt3.ggpht.test/avatar")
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
    fun `a playlists page reads its playlist lockups`() {
        val json =
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{"contents":[
              {"richItemRenderer":{"content":{"lockupViewModel":{"contentId":"PLmine","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST",
                "metadata":{"lockupMetadataViewModel":{"title":{"content":"Road trip"}}}}}}}
            ]}}}}]}}}
            """.trimIndent()

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(page.items.map { (it as FeedItem.PlaylistItem).playlist.id to it.playlist.name })
            .containsExactly("PLmine" to "Road trip")
    }

    @Test
    fun `an answer for nobody is marked logged out`() {
        val json = """{"responseContext":{"mainAppWebResponseContext":{"loggedOut":true}}}"""

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(page.loggedOut).isTrue()
        assertThat(page.items).isEmpty()
    }

    @Test
    fun `reads a section-list feed such as history, Shorts shelves included`() {
        val page =
            Json
                .parseToJsonElement(
                    """
                    {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
                      {"itemSectionRenderer":{"contents":[
                        {"videoRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"Today's video"}]}}},
                        {"reelShelfRenderer":{"items":[{"reelItemRenderer":{"videoId":"bbbbbbbbbbb","headline":{"simpleText":"A short"}}}]}}
                      ]}},
                      {"itemSectionRenderer":{"contents":[{"videoRenderer":{"videoId":"ccccccccccc","title":{"runs":[{"text":"Yesterday's"}]}}}]}},
                      {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"MORE"}}}}
                    ]}}}}]}}}
                    """.trimIndent(),
                ).toWebGridPage()

        val ids =
            page.items.map {
                when (it) {
                    is FeedItem.VideoItem -> it.video.id
                    is FeedItem.ShortItem -> it.video.id
                    else -> null
                }
            }
        assertThat(ids).containsExactly("aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc").inOrder()
        assertThat(page.continuation).isEqualTo("MORE")
    }

    @Test
    fun `history keeps the day each item sat under`() {
        val json =
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
              {"itemSectionRenderer":{"header":{"itemSectionHeaderRenderer":{"title":{"runs":[{"text":"Today"}]}}},
                "contents":[${video("aaaaaaaaaaa")},${video("bbbbbbbbbbb")}]}},
              {"itemSectionRenderer":{"header":{"itemSectionHeaderRenderer":{"title":{"simpleText":"Dec 6"}}},
                "contents":[${video("ccccccccccc")}]}}
            ]}}}}]}}}
            """.trimIndent()

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(page.items).hasSize(3)
        assertThat(page.sections).containsExactly("Today", "Today", "Dec 6").inOrder()
    }

    @Test
    fun `a first page offers the topic chips besides the one shown, each with its token`() {
        fun chip(
            title: String,
            token: String?,
            selected: Boolean = false,
        ): String {
            val endpoint = token?.let { ""","navigationEndpoint":{"continuationCommand":{"token":"$it"}}""" }.orEmpty()
            return """{"chipCloudChipRenderer":{"text":{"runs":[{"text":"$title"}]},"isSelected":$selected$endpoint}}"""
        }
        val json =
            """
            {"contents":{"twoColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"richGridRenderer":{
              "header":{"feedFilterChipBarRenderer":{"contents":[
                ${chip(
                "All",
                null,
                selected = true,
            )},${chip("Gaming", "CHIP-GAMING")},${chip("Mixes", "CHIP-MIXES")},${chip("Explore", null)}
              ]}},
              "contents":[${video("aaaaaaaaaaa")}]}}}}]}}}
            """.trimIndent()

        val page = Json.parseToJsonElement(json).toWebGridPage()

        assertThat(page.chips).containsExactly(WebChip("Gaming", "CHIP-GAMING"), WebChip("Mixes", "CHIP-MIXES")).inOrder()
    }
}
