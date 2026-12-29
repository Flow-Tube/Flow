package io.github.aedev.flow.auth.library

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.auth.sync.WatchLaterSyncState
import io.github.aedev.flow.auth.sync.orEmpty
import io.github.aedev.flow.auth.sync.savedShortsKey
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject
import javax.inject.Singleton

/** Takes a Short out of the account's Saved Shorts, by the token its card there carries: a playlist edit is refused. */
@Singleton
class SavedShortRemoval
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val syncState: WatchLaterSyncState,
    ) {
        /** False when the account does not hold [videoId], or YouTube refused. */
        suspend fun remove(videoId: String): Boolean {
            val account = accounts.current?.accountKey ?: return false
            val page = accounts.call("browse", buildJsonObject { put("browseId", "VLYS") }, CallPurpose.PERSONAL) as? SignedResult.Ok
            val token = page?.body?.let(::parseSavedShortTokens)?.get(videoId) ?: return false
            val fields = buildJsonObject { putJsonArray("feedbackTokens") { add(token) } }
            val removed = accounts.call("feedback", fields, CallPurpose.PERSONAL) is SignedResult.Ok
            // Flow took it out itself, so an Undo that keeps it in Flow is not mistaken for a removal made in YouTube's apps.
            if (removed) syncState.write(savedShortsKey(account)) { record -> record.orEmpty().let { it.copy(seen = it.seen - videoId) } }
            return removed
        }
    }

/** The token that takes each Short on a page of the account's Saved Shorts out of it, by video id. */
internal fun parseSavedShortTokens(body: JsonElement): Map<String, String> {
    val tokens = HashMap<String, String>()

    fun visit(node: JsonElement) {
        when (node) {
            is JsonObject -> {
                val short = node["shortsLockupViewModel"]
                if (short != null) {
                    val id = short.firstString("videoId")
                    val token = short.savedShortsToken()
                    if (id != null && token != null) tokens[id] = token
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
    visit(body)
    return tokens
}

private fun JsonElement.savedShortsToken(): String? =
    when (this) {
        is JsonObject -> {
            val own = this["feedbackEndpoint"]?.takeIf { it.firstString("playlistId") == "YS" }?.firstString("feedbackToken")
            own ?: values.firstNotNullOfOrNull { it.savedShortsToken() }
        }

        is JsonArray -> {
            firstNotNullOfOrNull { it.savedShortsToken() }
        }

        else -> {
            null
        }
    }
