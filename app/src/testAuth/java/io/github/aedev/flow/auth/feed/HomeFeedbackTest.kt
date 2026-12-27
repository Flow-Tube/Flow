package io.github.aedev.flow.auth.feed

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class HomeFeedbackTest {
    private fun item(
        icon: String,
        command: String,
    ) = """{"listItemViewModel":{"leadingImage":{"sources":[{"clientResource":{"imageName":"$icon"}}]},
        "rendererContext":{"commandContext":{"onTap":{"innertubeCommand":{$command}}}}}}"""

    private fun feedback(
        token: String,
        undo: String,
    ) = """"feedbackEndpoint":{"feedbackToken":"$token","actions":[{"replaceEnclosingAction":{"item":{"buttons":[
        {"serviceEndpoint":{"undoFeedbackEndpoint":{"undoToken":"$undo"}}}]}}}]}"""

    private fun card(
        id: String,
        vararg items: String,
    ) = """{"richItemRenderer":{"content":{"lockupViewModel":{"contentId":"$id","metadata":{"items":[${items.joinToString()}]}}}}}"""

    @Test
    fun `each card's choices are told apart by icon, with the token that takes them back`() {
        val page =
            Json.parseToJsonElement(
                "[" +
                    card("both", item("WATCH_LATER", ""), item("HIDE", feedback("n1", "u1")), item("REMOVE", feedback("h1", "u2"))) + "," +
                    card("hideOnly", item("HIDE", feedback("n2", "u3"))) + "," +
                    card("neither", item("SHARE", "")) + "]",
            )

        assertThat(parseCardFeedback(page)).containsExactly(
            "both",
            CardFeedback(FeedbackToken("n1", "u1"), FeedbackToken("h1", "u2")),
            "hideOnly",
            CardFeedback(FeedbackToken("n2", "u3")),
        )
    }
}
