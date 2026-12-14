package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class LibrarySongTest {
    private fun toggle(
        defaultIcon: String,
        defaultToken: String,
        toggledToken: String,
    ) = """{"toggleMenuServiceItemRenderer":{"defaultIcon":{"iconType":"$defaultIcon"},
        "defaultServiceEndpoint":{"feedbackEndpoint":{"feedbackToken":"$defaultToken"}},
        "toggledServiceEndpoint":{"feedbackEndpoint":{"feedbackToken":"$toggledToken"}}}}"""

    private fun song(
        id: String,
        menu: String,
    ) = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},
        "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"small"},{"url":"large"}]}}},
        "flexColumns":[
          {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Title $id"}]}}},
          {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[
            {"text":"Singer","navigationEndpoint":{"browseEndpoint":{"browseId":"UCsinger"}}},{"text":" • "},
            {"text":"Album","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_x"}}}]}}}],
        "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"3:05"}]}}}],
        "menu":{"menuRenderer":{"items":[$menu]}}}}"""

    @Test
    fun `reads each song with the token that takes it out of the library`() {
        val body =
            """{"contents":[${song("aaaaaaaaaaa", toggle("BOOKMARK", "remove-a", "add-a"))},
            ${song("bbbbbbbbbbb", toggle("BOOKMARK_BORDER", "add-b", "remove-b"))}]}"""

        val songs = parseLibrarySongs(Json.parseToJsonElement(body))

        assertThat(songs.map { it.video.id to it.removeToken }).containsExactly("aaaaaaaaaaa" to "remove-a", "bbbbbbbbbbb" to "remove-b")
        val first = songs.first().video
        assertThat(listOf(first.title, first.channelName, first.channelId, first.thumbnailUrl))
            .containsExactly("Title aaaaaaaaaaa", "Singer", "UCsinger", "large")
            .inOrder()
        assertThat(first.duration).isEqualTo(185)
        assertThat(first.isMusic).isTrue()
    }
}
