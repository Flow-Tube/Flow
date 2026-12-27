package io.github.aedev.flow.auth.livechat

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.repository.LiveChatRepository
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.channel.findFirstRenderer
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import io.github.aedev.flow.innertube.pages.youtubeText
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** What the account may do in one live chat. */
internal sealed interface ChatAccess {
    /** Messages are sent with [params]; YouTube cuts them at [maxLength] characters. */
    data class Open(
        val params: String,
        val clientIdPrefix: String,
        val maxLength: Int,
    ) : ChatAccess

    /** YouTube's own words for why the account cannot write, such as a members-only chat. */
    data class Closed(
        val reason: String,
    ) : ChatAccess
}

/** Reads what the account may write in a live chat, and sends its messages. */
@Singleton
class LiveChatSender
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val chats: LiveChatRepository,
    ) {
        private val sent = AtomicInteger()

        /** Null when the stream has no chat or YouTube did not say. */
        internal suspend fun access(videoId: String): ChatAccess? {
            val continuation = chats.initialContinuation(videoId) ?: return null
            val fields = buildJsonObject { put("continuation", continuation) }
            return (
                accounts.call(
                    "live_chat/get_live_chat",
                    fields,
                    CallPurpose.PERSONAL,
                ) as? SignedResult.Ok
            )?.body?.let(::parseChatAccess)
        }

        internal suspend fun send(
            access: ChatAccess.Open,
            text: String,
        ): ChatSend {
            val fields =
                buildJsonObject {
                    put("params", access.params)
                    put("clientMessageId", access.clientIdPrefix + sent.getAndIncrement())
                    putJsonObject("richMessage") { putJsonArray("textSegments") { addJsonObject { put("text", text) } } }
                }
            val answer = accounts.call("live_chat/send_message", fields, CallPurpose.PERSONAL) as? SignedResult.Ok
            return answer?.body?.let(::parseChatSend) ?: ChatSend.Refused(null)
        }
    }

internal sealed interface ChatSend {
    data object Sent : ChatSend

    /** [reason] is YouTube's own words, such as slow mode, when it gave any. */
    data class Refused(
        val reason: String?,
    ) : ChatSend
}

internal fun parseChatAccess(body: JsonElement): ChatAccess? {
    val panel = body.findFirstRenderer("actionPanel") ?: return null
    val input = panel.findFirstRenderer("liveChatMessageInputRenderer").objectOrNull()
    val endpoint = input?.findFirstRenderer("sendLiveChatMessageEndpoint").objectOrNull()
    val params = endpoint?.get("params").stringOrNull()
    if (input != null && params != null) {
        return ChatAccess.Open(
            params = params,
            clientIdPrefix = endpoint?.get("clientIdPrefix").stringOrNull().orEmpty(),
            maxLength = (input["maxCharacterLimit"] as? JsonPrimitive)?.intOrNull ?: DEFAULT_MAX_LENGTH,
        )
    }
    val restricted = panel.findFirstRenderer("liveChatRestrictedParticipationRenderer").objectOrNull()
    return restricted
        ?.get("message")
        .youtubeText()
        ?.takeIf(String::isNotBlank)
        ?.let(ChatAccess::Closed)
}

/** YouTube answers a message it took with the message itself, and one it did not with an error to show. */
internal fun parseChatSend(body: JsonElement): ChatSend {
    val fields = body.objectOrNull()
    val shown = fields?.get("actions").arrayOrNull()?.any { it.objectOrNull()?.contains("addChatItemAction") == true } == true
    if (shown) return ChatSend.Sent
    val error = fields?.get("errorMessage")
    return ChatSend.Refused(
        error
            ?.findFirstRenderer("errorText")
            .youtubeText()
            ?.takeIf(String::isNotBlank),
    )
}

private const val DEFAULT_MAX_LENGTH = 200
