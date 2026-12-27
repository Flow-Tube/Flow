package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentEditText
import io.github.aedev.flow.data.model.CommentMenuConfirm
import io.github.aedev.flow.data.model.CommentMenuKind
import io.github.aedev.flow.utils.protobuf.ProtobufWriter
import kotlinx.serialization.json.Json
import org.junit.Test
import java.util.Base64

class CommentCreatorActionsTest {
    private fun comment(
        heartState: String,
        toolbarSurface: String,
        commentSurface: String,
        author: String = """{"displayName":"@someone","channelId":"UCsomeone"}""",
    ): Comment =
        Json
            .parseToJsonElement(
                """
                {"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[
                  {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{"commentKey":"c-key","toolbarStateKey":"t-key",
                    "toolbarSurfaceKey":"s-key","commentSurfaceKey":"cs-key","commentId":"c1"}}}}
                ]}}],
                "frameworkUpdates":{"entityBatchUpdate":{"mutations":[
                  {"entityKey":"c-key","payload":{"commentEntityPayload":{"properties":{"commentId":"c1","toolbarStateKey":"t-key",
                    "content":{"content":"Nice"}},"author":$author,"toolbar":{"likeCountNotliked":"3"}}}},
                  {"entityKey":"t-key","payload":{"engagementToolbarStateEntityPayload":{"heartState":"$heartState"}}},
                  {"entityKey":"s-key","payload":{"engagementToolbarSurfaceEntityPayload":$toolbarSurface}},
                  {"entityKey":"cs-key","payload":{"commentSurfaceEntityPayload":$commentSurface}}
                ]}}}
                """.trimIndent(),
            ).toVideoCommentsPage(ownVideoId = null)
            .comments
            .single()

    private val creatorToolbar =
        """
        {"heartCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"HEART"}}},
         "unheartCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"UNHEART"}}}}
        """.trimIndent()

    private val creatorMenu =
        """
        {"menuCommand":{"innertubeCommand":{"menuEndpoint":{"menu":{"menuRenderer":{"items":[
          {"menuServiceItemRenderer":{"text":{"runs":[{"text":"Pin"}]},"icon":{"iconType":"KEEP"},
            "serviceEndpoint":{"confirmDialogEndpoint":{"content":{"confirmDialogRenderer":{"title":{"simpleText":"Pin this comment?"},
              "dialogMessages":[{"runs":[{"text":"It replaces the pinned one."}]}],
              "confirmButton":{"buttonRenderer":{"text":{"simpleText":"Pin"},
                "serviceEndpoint":{"performCommentActionEndpoint":{"action":"PIN"}}}}}}}}}},
          {"menuServiceItemRenderer":{"text":{"runs":[{"text":"Remove"}]},"icon":{"iconType":"DELETE"},
            "serviceEndpoint":{"performCommentActionEndpoint":{"action":"REMOVE"}}}},
          {"menuServiceItemRenderer":{"text":{"runs":[{"text":"Report"}]},"icon":{"iconType":"FLAG"},
            "serviceEndpoint":{"getReportFormEndpoint":{"params":"x"}}}}
        ]}}}}}}
        """.trimIndent()

    @Test
    fun `the creator can heart a comment and use YouTube's menu on it`() {
        val comment = comment("TOOLBAR_HEART_STATE_UNHEARTED_EDITABLE", creatorToolbar, creatorMenu)

        assertThat(comment.isHearted).isFalse()
        assertThat(comment.heartAction).isEqualTo("HEART")
        assertThat(comment.unheartAction).isEqualTo("UNHEART")
        assertThat(comment.menuActions.map { it.kind to it.action })
            .containsExactly(CommentMenuKind.PIN to "PIN", CommentMenuKind.DELETE to "REMOVE")
            .inOrder()
        assertThat(
            comment.menuActions
                .first()
                .confirm
                ?.title,
        ).isEqualTo("Pin this comment?")
        assertThat(
            comment.menuActions
                .first()
                .confirm
                ?.message,
        ).isEqualTo("It replaces the pinned one.")
        assertThat(comment.menuActions[1].confirm).isNull()
    }

    @Test
    fun `the menu on a toolbar gives the pin its panel's question and the delete its own`() {
        val pin =
            panelParams(title = "Pin this comment?", message = "It replaces the pinned one.", button = "Pin", action = "PIN-TOKEN")
        val toolbar =
            """
            {"menuCommand":{"innertubeCommand":{"menuEndpoint":{"menu":{"menuRenderer":{"items":[
              {"menuNavigationItemRenderer":{"text":{"runs":[{"text":"Pin"}]},"icon":{"iconType":"KEEP"},
                "navigationEndpoint":{"showEngagementPanelEndpoint":{"globalConfiguration":{"params":"$pin"}}}}},
              {"menuNavigationItemRenderer":{"text":{"runs":[{"text":"Edit"}]},"icon":{"iconType":"EDIT"},
                "navigationEndpoint":{"updateCommentDialogEndpoint":{"dialog":{"commentDialogRenderer":{
                  "editableText":{"runs":[{"text":"Nice "},{"text":"🎉"}]},
                  "submitButton":{"buttonRenderer":{"serviceEndpoint":{"updateCommentEndpoint":{"updateCommentParams":"EDIT-PARAMS"}}}}}}}}}},
              {"menuNavigationItemRenderer":{"text":{"runs":[{"text":"Delete"}]},"icon":{"iconType":"DELETE"},
                "navigationEndpoint":{"confirmDialogEndpoint":{"content":{"confirmDialogRenderer":{
                  "title":{"runs":[{"text":"Delete comment"}]},
                  "confirmButton":{"buttonRenderer":{"text":{"runs":[{"text":"Delete"}]},
                    "serviceEndpoint":{"performCommentActionEndpoint":{"action":"DELETE-TOKEN"}}}}}}}}}}
            ]}}}}}}
            """.trimIndent()

        val menu = comment("TOOLBAR_HEART_STATE_UNHEARTED_EDITABLE", toolbar, "{}").menuActions

        assertThat(menu.map { it.kind to it.action })
            .containsExactly(
                CommentMenuKind.PIN to "PIN-TOKEN",
                CommentMenuKind.EDIT to "EDIT-PARAMS",
                CommentMenuKind.DELETE to "DELETE-TOKEN",
            ).inOrder()
        assertThat(menu[1].edit).isEqualTo(CommentEditText("Nice 🎉", isReply = false))
        assertThat(menu.map { it.confirm })
            .containsExactly(
                CommentMenuConfirm("Pin this comment?", "It replaces the pinned one.", "Pin"),
                null,
                CommentMenuConfirm("Delete comment", null, "Delete"),
            ).inOrder()
    }

    @Test
    fun `a panel without a comment action is left out`() {
        assertThat(commentPanelDialog("not a dialog")).isNull()
        assertThat(commentPanelDialog(panelParams("Title", "Message", "OK", action = ""))).isNull()
    }

    private fun panelParams(
        title: String,
        message: String,
        button: String,
        action: String,
    ): String {
        fun ProtobufWriter.text(
            number: Int,
            text: String,
        ) = writeMessage(number) { writeMessage(1) { writeString(1, text) } }
        val bytes =
            ProtobufWriter.encode {
                writeMessage(104) {
                    writeMessage(3) {
                        writeMessage(79289575) {
                            writeMessage(1) {
                                writeMessage(64099105) {
                                    text(1, title)
                                    text(8, message)
                                    writeMessage(12) {
                                        writeMessage(65153809) {
                                            text(5, button)
                                            writeMessage(7) { writeMessage(65929205) { writeString(1, action) } }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        return Base64.getUrlEncoder().encodeToString(bytes).replace("=", "%3D")
    }

    @Test
    fun `a heart the creator can take back still shows as a heart`() {
        assertThat(comment("TOOLBAR_HEART_STATE_HEARTED_EDITABLE", creatorToolbar, "{}").isHearted).isTrue()
        assertThat(comment("TOOLBAR_HEART_STATE_HEARTED", "{}", "{}").isHearted).isTrue()
    }

    @Test
    fun `a viewer's own comment is marked as theirs`() {
        val own = comment("TOOLBAR_HEART_STATE_UNHEARTED", "{}", "{}", """{"displayName":"@me","isCurrentUser":true}""")

        assertThat(own.isOwn).isTrue()
        assertThat(own.heartAction).isNull()
        assertThat(own.menuActions).isEmpty()
    }
}
