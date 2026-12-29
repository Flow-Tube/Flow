package io.github.aedev.flow.auth.livechat

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class LiveChatSenderTest {
    private fun access(panel: String) =
        parseChatAccess(Json.parseToJsonElement("""{"continuationContents":{"liveChatContinuation":{"actionPanel":$panel}}}"""))

    @Test
    fun `an open chat gives what a message is sent with`() {
        val panel =
            """{"liveChatMessageInputRenderer":{"maxCharacterLimit":150,"sendButton":{"buttonRenderer":{"serviceEndpoint":{
              "sendLiveChatMessageEndpoint":{"params":"PARAMS","clientIdPrefix":"PRE"}}}}}}"""
        assertThat(access(panel)).isEqualTo(ChatAccess.Open("PARAMS", "PRE", 150))
    }

    @Test
    fun `a closed chat says why, and a chat with no panel says nothing`() {
        val panel = """{"liveChatRestrictedParticipationRenderer":{"message":{"runs":[{"text":"Members only"}]}}}"""
        assertThat(access(panel)).isEqualTo(ChatAccess.Closed("Members only"))
        assertThat(parseChatAccess(Json.parseToJsonElement("""{"continuationContents":{}}"""))).isNull()
    }

    @Test
    fun `a message counts as sent only when YouTube answers with it`() {
        val sent = """{"actions":[{"addChatItemAction":{"item":{}}}]}"""
        val slow = """{"errorMessage":{"liveChatTextActionsErrorMessageRenderer":{"errorText":{"runs":[{"text":"Slow mode is on"}]}}}}"""
        assertThat(parseChatSend(Json.parseToJsonElement(sent))).isEqualTo(ChatSend.Sent)
        assertThat(parseChatSend(Json.parseToJsonElement(slow))).isEqualTo(ChatSend.Refused("Slow mode is on"))
        assertThat(parseChatSend(Json.parseToJsonElement("{}"))).isEqualTo(ChatSend.Refused(null))
    }
}
