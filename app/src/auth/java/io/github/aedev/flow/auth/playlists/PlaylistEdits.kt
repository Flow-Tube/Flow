package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val STATUS_SUCCEEDED = "STATUS_SUCCEEDED"

/**
 * Adds [videoId] to one of the account's playlists, Watch later included, or takes it out; false when YouTube refused,
 * null when the network did not get it there.
 */
internal suspend fun YouTubeAccounts.editPlaylist(
    playlistId: String,
    videoId: String,
    saved: Boolean,
): Boolean? {
    val fields =
        buildJsonObject {
            put("playlistId", playlistId)
            putJsonArray("actions") {
                add(
                    buildJsonObject {
                        if (saved) {
                            put("action", "ACTION_ADD_VIDEO")
                            put("addedVideoId", videoId)
                        } else {
                            put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID")
                            put("removedVideoId", videoId)
                        }
                    },
                )
            }
        }
    val result =
        when (val sent = call("browse/edit_playlist", fields, CallPurpose.PERSONAL)) {
            is SignedResult.Ok -> sent
            is SignedResult.Failed -> return if (sent.status == null) null else false
            else -> return false
        }
    val status = result.body["status"].stringOrNull()
    return status == null || status == STATUS_SUCCEEDED
}

/** Sends [actions] to the account's [playlistId] in one edit, through YouTube Music when [music]; false when YouTube refused. */
internal suspend fun YouTubeAccounts.editPlaylist(
    playlistId: String,
    actions: List<JsonObject>,
    music: Boolean = false,
): Boolean = actions.isEmpty() || sendPlaylistEdit(playlistId, actions, music) != null

/** What YouTube answered to [actions] on the account's [playlistId]; null when it refused. */
internal suspend fun YouTubeAccounts.sendPlaylistEdit(
    playlistId: String,
    actions: List<JsonObject>,
    music: Boolean = false,
): JsonObject? {
    val fields =
        buildJsonObject {
            put("playlistId", playlistId)
            putJsonArray("actions") { actions.forEach { add(it) } }
        }
    val result =
        if (music) {
            call("browse/edit_playlist", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
        } else {
            call("browse/edit_playlist", fields, CallPurpose.PERSONAL)
        } as? SignedResult.Ok ?: return null
    val status = result.body["status"].stringOrNull()
    return result.body.takeIf { status == null || status == STATUS_SUCCEEDED }
}

internal fun playlistAction(
    action: String,
    vararg values: Pair<String, String>,
): JsonObject =
    buildJsonObject {
        put("action", action)
        values.forEach { (key, value) -> put(key, value) }
    }

/**
 * The edits, of [size] videos at most, that add [videoIds] in their order; YouTube leaves out those the playlist already
 * holds. A playlist that [addsOnTop], as Watch later does, keeps the order within an edit, so its last videos go first.
 */
internal fun addEdits(
    videoIds: List<String>,
    size: Int,
    addsOnTop: Boolean,
): List<List<JsonObject>> {
    val edits =
        videoIds
            .distinct()
            .map { playlistAction("ACTION_ADD_VIDEO", "addedVideoId" to it, "dedupeOption" to "DEDUPE_OPTION_DROP_DUPLICATE") }
            .chunked(size)
    return if (addsOnTop) edits.asReversed() else edits
}

/** One move of a playlist edit: [setVideoId] goes before [successor], or to the end when there is none. */
internal data class PlaylistMove(
    val setVideoId: String,
    val successor: String?,
)

/**
 * The fewest moves that put [current], each a video id and its entry's id in the playlist, in [order] by video id:
 * entries already in order stay put, the rest move before the entry that follows them, the last ones first, so each
 * move lands next to an entry already in place. A single drag is a single move.
 */
internal fun playlistMoves(
    current: List<Pair<String, String>>,
    order: List<String>,
): List<PlaylistMove> {
    val entryOf = current.toMap()
    val target = order.mapNotNull(entryOf::get).distinct()
    val position = current.withIndex().associate { (index, entry) -> entry.second to index }
    val positions = target.map { position.getValue(it) }
    val kept = longestIncreasing(positions).mapTo(HashSet()) { target[it] }
    val moves = mutableListOf<PlaylistMove>()
    for (index in target.indices.reversed()) {
        val entry = target[index]
        if (entry !in kept) moves += PlaylistMove(entry, target.getOrNull(index + 1))
    }
    return moves
}

/** The indexes of one longest strictly increasing run through [values], in order. */
private fun longestIncreasing(values: List<Int>): List<Int> {
    if (values.isEmpty()) return emptyList()
    val tails = mutableListOf<Int>()
    val previous = IntArray(values.size) { -1 }
    for (index in values.indices) {
        var low = 0
        var high = tails.size
        while (low < high) {
            val mid = (low + high) / 2
            if (values[tails[mid]] < values[index]) low = mid + 1 else high = mid
        }
        if (low > 0) previous[index] = tails[low - 1]
        if (low == tails.size) tails += index else tails[low] = index
    }
    val run = ArrayDeque<Int>()
    var index = tails.last()
    while (index >= 0) {
        run.addFirst(index)
        index = previous[index]
    }
    return run.toList()
}
