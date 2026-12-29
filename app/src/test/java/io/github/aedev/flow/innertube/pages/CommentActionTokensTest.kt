package io.github.aedev.flow.innertube.pages

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import org.junit.Test

class CommentActionTokensTest {
    private fun page(surface: String?) =
        """
        {"onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[
          {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{
            "commentKey":"c-key","toolbarStateKey":"t-key","toolbarSurfaceKey":"s-key","commentId":"c1"}}}}
        ]}}],
        "frameworkUpdates":{"entityBatchUpdate":{"mutations":[
          {"entityKey":"c-key","payload":{"commentEntityPayload":{"properties":{"commentId":"c1","toolbarStateKey":"t-key","content":{"content":"Nice"}},
            "author":{"displayName":"@someone"},"toolbar":{"likeCountNotliked":"3"}}}},
          {"entityKey":"t-key","payload":{"engagementToolbarStateEntityPayload":{"likeState":"TOOLBAR_LIKE_STATE_LIKED"}}}
          ${surface?.let { surfaceMutation(it) }.orEmpty()}
        ]}}}
        """.trimIndent()

    private fun surfaceMutation(payload: String) = """,{"entityKey":"s-key","payload":{"engagementToolbarSurfaceEntityPayload":$payload}}"""

    @Test
    fun `a signed-in comment carries its like, unlike and reply tokens`() {
        val surface =
            """
            {"likeCommand":{"innertubeCommand":{"commandExecutorCommand":{"commands":[
                {"performCommentActionEndpoint":{"action":"LIKE-TOKEN"}}]}}},
             "unlikeCommand":{"innertubeCommand":{"performCommentActionEndpoint":{"action":"UNLIKE-TOKEN"}}},
             "replyCommand":{"innertubeCommand":{"showDialogCommand":{"panelLoadingStrategy":{"inlineContent":{"dialogViewModel":
                {"createCommentReplyEndpoint":{"createReplyParams":"REPLY-PARAMS"}}}}}}}}
            """.trimIndent()

        val comment =
            Json
                .parseToJsonElement(page(surface))
                .toVideoCommentsPage(ownVideoId = null)
                .comments
                .single()

        assertThat(comment.likeAction).isEqualTo("LIKE-TOKEN")
        assertThat(comment.unlikeAction).isEqualTo("UNLIKE-TOKEN")
        assertThat(comment.replyParams).isEqualTo("REPLY-PARAMS")
        assertThat(comment.isLiked).isTrue()
    }

    @Test
    fun `a comment read signed out has no tokens`() {
        val comment =
            Json
                .parseToJsonElement(page(surface = null))
                .toVideoCommentsPage(ownVideoId = null)
                .comments
                .single()

        assertThat(comment.likeAction).isNull()
        assertThat(comment.unlikeAction).isNull()
        assertThat(comment.replyParams).isNull()
    }
}
