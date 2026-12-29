package io.github.aedev.flow.auth.feed

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.arrayOrNull
import io.github.aedev.flow.innertube.pages.objectOrNull
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject
import javax.inject.Singleton

/** One choice of a card's menu: [token] makes it on the account, [undo] takes it back. */
internal data class FeedbackToken(
    val token: String,
    val undo: String?,
)

/** What a card of the account's Home lets the viewer tell YouTube. */
internal data class CardFeedback(
    val notInterested: FeedbackToken? = null,
    val hideChannel: FeedbackToken? = null,
)

/**
 * The feedback tokens of the cards on the account's Home, the only place YouTube hands them out: a video met anywhere
 * else has none, and saying "Not interested" there stays in Flow.
 */
@Singleton
class HomeFeedback
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
    ) {
        private val cards =
            object : LinkedHashMap<String, CardFeedback>() {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CardFeedback>?) = size > REMEMBERED
            }

        /** Whose Home the tokens came from; they are never sent as another account. */
        private var account: String? = null

        /** Undo tokens of the choices sent, by the video or channel they were about. */
        private val sent = HashMap<String, String>()

        fun note(page: JsonElement) {
            val found = parseCardFeedback(page)
            synchronized(cards) {
                val now = accounts.current?.accountKey
                if (now != account) {
                    cards.clear()
                    synchronized(sent) { sent.clear() }
                    account = now
                }
                cards.putAll(found)
            }
        }

        internal suspend fun notInterested(videoId: String) = choose(videoId, card(videoId)?.notInterested)

        internal suspend fun hideChannel(
            videoId: String,
            channelId: String,
        ) = choose(channelId, card(videoId)?.hideChannel)

        /** Takes back the choice sent about [subject]; null when none was. */
        internal suspend fun undo(subject: String): Boolean? =
            if (isTheirs()) synchronized(sent) { sent.remove(subject) }?.let { accounts.sendFeedback(it) } else null

        /** Null when the card carried no such choice. */
        private suspend fun choose(
            subject: String,
            choice: FeedbackToken?,
        ): Boolean? {
            choice ?: return null
            choice.undo?.let { synchronized(sent) { sent[subject] = it } }
            return accounts.sendFeedback(choice.token)
        }

        private fun card(videoId: String): CardFeedback? = if (isTheirs()) synchronized(cards) { cards[videoId] } else null

        private fun isTheirs(): Boolean = accounts.current?.accountKey.let { it != null && it == synchronized(cards) { account } }

        private companion object {
            const val REMEMBERED = 1_000
        }
    }

/** Sends one of the tokens YouTube put on a menu item or button; false when it was not taken. */
internal suspend fun YouTubeAccounts.sendFeedback(token: String): Boolean {
    val fields = buildJsonObject { putJsonArray("feedbackTokens") { add(token) } }
    val answer =
        call("feedback", fields, CallPurpose.PERSONAL, YouTube.liveWebClient(YouTubeClient.WEB)) as? SignedResult.Ok ?: return false
    val processed =
        answer.body["feedbackResponses"]
            .arrayOrNull()
            ?.firstOrNull()
            .objectOrNull()
            ?.get("isProcessed")
            .stringOrNull()
    return processed != "false"
}

/** Every card's menu items that send feedback, told apart by their icons, which are the same in every language. */
internal fun parseCardFeedback(page: JsonElement): Map<String, CardFeedback> {
    val cards = HashMap<String, CardFeedback>()

    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val card = node["lockupViewModel"].objectOrNull()
                val videoId = card?.get("contentId").stringOrNull()
                if (card != null && videoId != null) {
                    cards[videoId] =
                        CardFeedback(notInterested = card.menuFeedback("HIDE"), hideChannel = card.menuFeedback("REMOVE"))
                } else {
                    node.values.forEach(::visit)
                }
            }

            is JsonArray -> {
                node.forEach(::visit)
            }

            else -> {}
        }
    }
    visit(page)
    return cards.filterValues { it.notInterested != null || it.hideChannel != null }
}

private fun JsonElement.menuFeedback(icon: String): FeedbackToken? {
    val item =
        firstObject("listItemViewModel") { item ->
            item["leadingImage"]?.firstObject("clientResource") { it["imageName"].stringOrNull() == icon } != null
        }
            ?: return null
    val token = item.firstObject("feedbackEndpoint") { true }?.get("feedbackToken").stringOrNull() ?: return null
    return FeedbackToken(token, item.firstObject("undoFeedbackEndpoint") { true }?.get("undoToken").stringOrNull())
}

private fun JsonElement.firstObject(
    key: String,
    matches: (JsonObject) -> Boolean,
): JsonObject? =
    when (this) {
        is JsonObject -> this[key].objectOrNull()?.takeIf(matches) ?: values.firstNotNullOfOrNull { it.firstObject(key, matches) }
        is JsonArray -> firstNotNullOfOrNull { it.firstObject(key, matches) }
        else -> null
    }
