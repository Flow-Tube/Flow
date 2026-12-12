package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.data.model.CommentMenuKind
import kotlinx.serialization.json.Json
import org.junit.Test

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
