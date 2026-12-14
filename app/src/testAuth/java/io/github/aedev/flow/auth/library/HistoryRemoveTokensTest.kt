package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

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
}
