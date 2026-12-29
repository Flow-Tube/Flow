package io.github.aedev.flow.auth.sync

import io.github.aedev.flow.auth.account.AccountSettings
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.data.local.LikedVideosRepository
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** What to do with Flow's own rating after reading the account's on a watch page. */
internal enum class DislikeChange { SET, CLEAR }

/**
 * Brings a dislike in step when its video is opened: YouTube lists dislikes nowhere, and only a video's own watch page
 * tells. Likes are left to [LikeSync], which reads them as a list.
 */
@Singleton
class WatchPageRating
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val settings: AccountSettings,
        private val likes: LikedVideosRepository,
        private val state: LikeSyncState,
        private val actions: YouTubeAccountActions,
    ) {
        suspend fun onWatchPage(
            videoId: String,
            page: JsonElement,
        ) {
            if (!settings.mirrorActions.first()) return
            val account = accounts.current?.accountKey ?: return
            val disliked = accountDislikes(page) ?: return
            if (actions.ratedLately(videoId)) return
            val record = state.read(account)
            if (videoId in record?.pending.orEmpty()) return
            val change = dislikeChange(disliked, likes.getLikeState(videoId).first(), known = videoId in record?.disliked.orEmpty())
            when (change) {
                DislikeChange.SET -> {
                    likes.dislikeVideo(videoId)
                }

                DislikeChange.CLEAR -> {
                    likes.removeLikeState(videoId)
                }

                null -> {}
            }
            state.disliked(account, videoId, disliked)
        }
    }

/**
 * A dislike on the account is Flow's too. One gone from it is taken back in Flow only when the account was [known] to
 * have had it: a dislike made in Flow before signing in was never the account's.
 */
internal fun dislikeChange(
    onAccount: Boolean,
    local: String?,
    known: Boolean,
): DislikeChange? =
    when {
        onAccount && local != DISLIKED -> DislikeChange.SET
        !onAccount && local == DISLIKED && known -> DislikeChange.CLEAR
        else -> null
    }

/** Whether the account dislikes the video of a watch [page]; null when the page was not answered for an account. */
internal fun accountDislikes(page: JsonElement): Boolean? {
    val context = (page as? JsonObject)?.get("responseContext") as? JsonObject
    val loggedOut = (context?.get("mainAppWebResponseContext") as? JsonObject)?.get("loggedOut") as? JsonPrimitive
    if (loggedOut?.contentOrNull != "false") return null
    val status = (page["contents"]?.firstObject("likeStatusEntity")?.get("likeStatus") as? JsonPrimitive)?.contentOrNull
    return status?.let { it == "DISLIKE" }
}

private fun JsonElement.firstObject(key: String): JsonObject? =
    when (this) {
        is JsonObject -> this[key] as? JsonObject ?: values.firstNotNullOfOrNull { it.firstObject(key) }
        is JsonArray -> firstNotNullOfOrNull { it.firstObject(key) }
        else -> null
    }

private const val DISLIKED = "DISLIKED"
