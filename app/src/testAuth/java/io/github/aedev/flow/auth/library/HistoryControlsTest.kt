package io.github.aedev.flow.auth.library

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class HistoryControlsTest {
    private fun page(toggleIcon: String) =
        Json.parseToJsonElement(
            """{"secondaryContents":{"browseFeedActionsRenderer":{"contents":[{"searchBoxRenderer":{}},
            {"buttonRenderer":{"icon":{"iconType":"DELETE"},"navigationEndpoint":{"feedbackEndpoint":{"feedbackToken":"clear"}}}},
            {"buttonRenderer":{"icon":{"iconType":"$toggleIcon"},"targetId":"history-watch-pause-resume-toggle",
            "navigationEndpoint":{"feedbackEndpoint":{"feedbackToken":"toggle"}}}}]}}}""",
        )

    @Test
    fun `the toggle's icon says whether the history records`() {
        assertThat(parseHistoryControls(page("PAUSE_OUTLINED"))).isEqualTo(HistoryControls(paused = false, "toggle", "clear"))
        assertThat(parseHistoryControls(page("PLAY_ARROW"))?.paused).isTrue()
    }

    @Test
    fun `a page without the buttons says nothing`() {
        assertThat(parseHistoryControls(Json.parseToJsonElement("""{"contents":[]}"""))).isNull()
    }
}
