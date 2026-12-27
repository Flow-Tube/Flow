package io.github.aedev.flow.auth.playlists

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class PlaylistCollaborationTest {
    private fun editor(toggled: Boolean) =
        Json.parseToJsonElement(
            """{"actions":[{"openPopupAction":{"popup":{"formPopupRenderer":{"form":{"formRenderer":{"fields":[
              {"toggleFormFieldRenderer":{"toggled":$toggled,"toggleOnAction":{"playlistEditEndpoint":{"playlistId":"PL1","actions":[
                {"action":"ACTION_SET_CLOSED_TO_CONTRIBUTIONS","closedToContributions":false}]}}}}]}}}}}}]}""",
        )

    @Test
    fun `the collaborators switch is read, and its absence is not taken for off`() {
        assertThat(parseCollaboration(editor(true))).isTrue()
        assertThat(parseCollaboration(editor(false))).isFalse()
        assertThat(parseCollaboration(Json.parseToJsonElement("""{"actions":[]}"""))).isNull()
    }

    @Test
    fun `only a link that lets others join counts as an invite`() {
        val body =
            """{"a":{"url":"https://www.youtube.com/playlist?list=PL1"},
              "b":[{"link":"https://www.youtube.com/playlist?list=PL1&jct=TOKEN"}]}"""
        assertThat(parseInviteLink(Json.parseToJsonElement(body))).isEqualTo("https://www.youtube.com/playlist?list=PL1&jct=TOKEN")
        assertThat(parseInviteLink(Json.parseToJsonElement("""{"url":"https://www.youtube.com/playlist?list=PL1"}"""))).isNull()
    }

    @Test
    fun `opening a playlist sends closed as false`() {
        assertThat(collaborationAction(true).toString())
            .isEqualTo("""{"action":"ACTION_SET_CLOSED_TO_CONTRIBUTIONS","closedToContributions":false}""")
    }
}
