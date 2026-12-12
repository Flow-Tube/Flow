package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val STATUS_SUCCEEDED = "STATUS_SUCCEEDED"

/** Adds [videoId] to one of the account's playlists, Watch later included, or takes it out; false when YouTube refused. */
internal suspend fun YouTubeAccounts.editPlaylist(
    playlistId: String,
    videoId: String,
    saved: Boolean,
): Boolean {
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
    val result = call("browse/edit_playlist", fields, CallPurpose.PERSONAL) as? SignedResult.Ok ?: return false
    val status = result.body["status"].stringOrNull()
    return status == null || status == STATUS_SUCCEEDED
}
