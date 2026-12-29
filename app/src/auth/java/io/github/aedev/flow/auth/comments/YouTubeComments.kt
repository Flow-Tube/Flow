package io.github.aedev.flow.auth.comments

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.model.Comment
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.channel.findFirstRenderer
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import io.github.aedev.flow.innertube.pages.toPostedComment
import io.github.aedev.flow.utils.protobuf.ProtobufWriter
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

/** The account's comment calls: a like or unlike by its token, a new comment, a reply. */
@Singleton
class YouTubeComments
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
    ) {
        suspend fun perform(action: String): Boolean {
            val fields = buildJsonObject { putJsonArray("actions") { add(action) } }
            val body = ok(accounts.call("comment/perform_comment_action", fields, CallPurpose.PERSONAL)) ?: return false
            return body["actionResults"].arrayOrNull().orEmpty().all { result ->
                result
                    .objectOrNull()
                    ?.get("status")
                    .stringOrNull()
                    .let { it == null || it == STATUS_SUCCEEDED }
            }
        }

        suspend fun comment(
            videoId: String,
            text: String,
        ): Sent? =
            send("comment/create_comment", videoId) {
                put("commentText", text)
                put("createCommentParams", createCommentParams(videoId))
            }

        suspend fun reply(
            videoId: String,
            replyParams: String,
            text: String,
        ): Sent? =
            send("comment/create_comment_reply", videoId) {
                put("commentText", text)
                put("createReplyParams", replyParams)
            }

        /** Gives one of the account's comments or replies a new text, with the parameters its Edit entry carried. */
        suspend fun edit(
            videoId: String,
            params: String,
            text: String,
            isReply: Boolean,
        ): Sent? =
            if (isReply) {
                send("comment/update_comment_reply", videoId) {
                    put("replyText", text)
                    put("updateReplyParams", params)
                }
            } else {
                send("comment/update_comment", videoId) {
                    put("commentText", text)
                    put("updateCommentParams", params)
                }
            }

        /** YouTube took the text; [comment] is what it answered with, null when the answer could not be read. */
        class Sent(
            val comment: Comment?,
        )

        /** Null when YouTube refused: it can answer 200 with a failed action result. */
        private suspend fun send(
            endpoint: String,
            videoId: String,
            fields: JsonObjectBuilder.() -> Unit,
        ): Sent? {
            val body = ok(accounts.call(endpoint, buildJsonObject(fields), CallPurpose.PERSONAL)) ?: return null
            val result =
                body
                    .findFirstRenderer("actionResult")
                    .objectOrNull()
                    ?.get("status")
                    .stringOrNull()
            return if (result == null || result == STATUS_SUCCEEDED) Sent(body.toPostedComment(videoId)) else null
        }

        private fun ok(result: SignedResult): JsonObject? = (result as? SignedResult.Ok)?.body

        companion object {
            private const val STATUS_SUCCEEDED = "STATUS_SUCCEEDED"

            /** Protobuf `{2: videoId}`, base64url without padding: the parameters of a new comment on a video. */
            internal fun createCommentParams(videoId: String): String =
                Base64.getUrlEncoder().withoutPadding().encodeToString(ProtobufWriter.encode { writeString(2, videoId) })
        }
    }
