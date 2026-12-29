package io.github.aedev.flow.auth.account

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.auth.session.Identity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class ChannelChoiceTest {
    private fun item(
        name: String,
        handle: String,
        selected: Boolean,
        tokens: String,
    ) = """{"accountItem":{"accountName":{"simpleText":"$name"},"channelHandle":{"simpleText":"$handle"},
        "accountPhoto":{"thumbnails":[{"url":"https://yt3/$handle=s48"},{"url":"https://yt3/$handle=s88"}]},
        "isSelected":$selected,"serviceEndpoint":{"selectActiveIdentityEndpoint":{"supportedTokens":[$tokens]}}}}"""

    @Test
    fun `reads the channels that switch by identity and skips another Google account`() {
        val body =
            """
            {"data":{"actions":[{"getMultiPageMenuAction":{"menu":{"multiPageMenuRenderer":{"sections":[
              {"accountSectionListRenderer":{"contents":[{"accountItemSectionRenderer":{"contents":[
                ${item("Me", "@me", true, """{"datasyncIdToken":{"datasyncIdToken":"user1||"}}""")},
                ${item(
                "Band",
                "@band",
                false,
                """{"pageIdToken":{"pageId":"page9"}},{"datasyncIdToken":{"datasyncIdToken":"page9||user1"}}""",
            )},
                ${item("Other", "@other", false, """{"accountSigninToken":{"signinUrl":"https://accounts.google.com/x"}}""")}
              ]}}]}}
            ]}}}}]}}
            """.trimIndent()

        val channels = parseChannelSwitcher(Json.parseToJsonElement(body).jsonObject)

        assertThat(channels.map { it.name to it.identity })
            .containsExactly(
                "Me" to Identity("user1||"),
                "Band" to Identity("page9||user1", pageId = "page9"),
            ).inOrder()
        assertThat(channels.first().isSelected).isTrue()
        assertThat(channels.first().avatarUrl).isEqualTo("https://yt3/@me=s88")
        assertThat(channels[1].handle).isEqualTo("@band")
    }
}
