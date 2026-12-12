package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import javax.inject.Inject
import javax.inject.Singleton

/** Saves videos to the account's own YouTube playlists and takes them out again. */
@Singleton
class YouTubePlaylistEditor
    @Inject
    constructor(
        private val accounts: YouTubeAccounts,
        private val playlistCache: YouTubePlaylistRepository,
    ) : AccountPlaylists {
        override val groupLabel: Int = R.string.auth_playlists_group
        override val failedLabel: Int = R.string.auth_playlists_failed

        override fun privacyLabel(privacy: PlaylistPrivacy): Int =
            when (privacy) {
                PlaylistPrivacy.PUBLIC -> R.string.auth_playlist_public
                PlaylistPrivacy.UNLISTED -> R.string.auth_playlist_unlisted
                PlaylistPrivacy.PRIVATE -> R.string.auth_playlist_private
            }

        override suspend fun choicesFor(videoId: String): Result<List<AccountPlaylistChoice>>? {
            val fields = buildJsonObject { putJsonArray("videoIds") { add(videoId) } }
            return when (val result = accounts.call("playlist/get_add_to_playlist", fields, CallPurpose.PERSONAL)) {
                is SignedResult.Ok -> Result.success(parseAddToPlaylist(result.body))
                SignedResult.NotSigned -> null
                is SignedResult.Expired, is SignedResult.Failed -> Result.failure(IllegalStateException("$result"))
            }
        }

        override suspend fun setSaved(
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
            val result = accounts.call("browse/edit_playlist", fields, CallPurpose.PERSONAL) as? SignedResult.Ok ?: return false
            val status = result.body["status"].stringOrNull()
            if (status != null && status != STATUS_SUCCEEDED) return false
            playlistCache.trimMemory()
            return true
        }

        private companion object {
            const val STATUS_SUCCEEDED = "STATUS_SUCCEEDED"
        }
    }
