package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test
import java.time.LocalDate

class HistoryRemoveTokensTest {
    private fun removeCommand(token: String) =
        """{"listItemViewModel":{"title":{"content":"Remove from watch history"},
        "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{"feedbackEndpoint":{"feedbackToken":"$token"}}}}}}}"""

    @Test
    fun `each video and Short of the history keeps its own remove token`() {
        val body =
            """{"contents":[
              {"lockupViewModel":{"contentId":"aaaaaaaaaaa","metadata":{"menu":{"items":[${removeCommand("video-token")}]}}}},
              {"shortsLockupViewModel":{"onTap":{"innertubeCommand":{"reelWatchEndpoint":{"videoId":"bbbbbbbbbbb"}}},
                "menuOnTap":{"innertubeCommand":{"showSheetCommand":{"items":[${removeCommand("short-token")}]}}}}},
              {"lockupViewModel":{"contentId":"ccccccccccc"}}
            ]}"""

        assertThat(parseHistoryRemoveTokens(Json.parseToJsonElement(body)))
            .containsExactly("aaaaaaaaaaa", "video-token", "bbbbbbbbbbb", "short-token")
    }

    @Test
    fun `a song gives its remove token for each day it was played, never its save or pin token`() {
        fun row(
            id: String,
            token: String,
        ) = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"menu":{"menuRenderer":{"items":[
            {"toggleMenuServiceItemRenderer":{"defaultIcon":{"iconType":"BOOKMARK_BORDER"},"e":{"feedbackToken":"SAVE"}}},
            {"menuServiceItemRenderer":{"icon":{"iconType":"QUEUE_PLAY_NEXT"},"e":{"feedbackToken":"OTHER"}}},
            {"menuServiceItemRenderer":{"icon":{"iconType":"REMOVE_FROM_HISTORY"},"e":{"feedbackToken":"$token"}}}]}}}}"""
        val body =
            kotlinx.serialization.json.Json
                .parseToJsonElement("[${row("a", "A1")},${row("b", "B")},${row("a", "A2")}]")

        assertThat(parseMusicHistoryRemoveTokens(body, "a")).containsExactly("A1", "A2").inOrder()
        assertThat(parseMusicHistoryRemoveTokens(body, "c")).isEmpty()
    }

    @Test
    fun `songs played are read by day, once each, and a section without a day is left out`() {
        fun row(id: String) =
            """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"$id"},"flexColumns":[
            {"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song $id"}]}}}]}}"""

        fun shelf(
            title: String,
            vararg ids: String,
        ) = """{"musicShelfRenderer":{"title":{"runs":[{"text":"$title"}]},"contents":[${ids.joinToString(transform = ::row)}]}}"""
        val body =
            Json.parseToJsonElement("[${shelf("Today", "a", "b")},${shelf("Yesterday", "a", "c")},${shelf("November 2026", "d")}]")
        val today = LocalDate.of(2026, 12, 30)

        val played = parseMusicHistory(body, today)

        assertThat(played.map { it.first.id to it.second })
            .containsExactly("a" to today, "b" to today, "c" to today.minusDays(1))
            .inOrder()
        assertThat(played.first().first.isMusic).isTrue()
    }
}
