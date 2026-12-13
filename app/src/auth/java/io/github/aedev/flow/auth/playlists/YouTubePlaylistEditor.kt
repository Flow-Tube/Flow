package io.github.aedev.flow.auth.playlists

import io.github.aedev.flow.R
import io.github.aedev.flow.auth.account.AuthRequestSigner
import io.github.aedev.flow.auth.account.SignedResult
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.account.accountKey
import io.github.aedev.flow.auth.library.YouTubeLibrary
import io.github.aedev.flow.auth.signing.CallPurpose
import io.github.aedev.flow.data.account.AccountList
import io.github.aedev.flow.data.account.AccountPlaylistChoice
import io.github.aedev.flow.data.account.AccountPlaylists
import io.github.aedev.flow.data.account.PlaylistPrivacy
import io.github.aedev.flow.data.repository.YouTubePlaylistRepository
import io.github.aedev.flow.innertube.models.YouTubeClient
import io.github.aedev.flow.innertube.pages.stringOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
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
        private val library: YouTubeLibrary,
        private val kinds: AccountPlaylistKinds,
        private val signer: AuthRequestSigner,
    ) : AccountPlaylists {
        override fun privacyLabel(privacy: PlaylistPrivacy): Int =
            when (privacy) {
                PlaylistPrivacy.PUBLIC -> R.string.auth_playlist_public
                PlaylistPrivacy.UNLISTED -> R.string.auth_playlist_unlisted
                PlaylistPrivacy.PRIVATE -> R.string.auth_playlist_private
            }

        override suspend fun choicesFor(
            videoId: String,
            music: Boolean,
        ): Result<List<AccountPlaylistChoice>>? =
            coroutineScope {
                val covers = async { library.playlists(music = true).first() + library.playlists(music = false).first() }
                val fields = buildJsonObject { putJsonArray("videoIds") { add(videoId) } }
                when (val result = accounts.call("playlist/get_add_to_playlist", fields, CallPurpose.PERSONAL)) {
                    is SignedResult.Ok -> {
                        val choices = parseAddToPlaylist(result.body)
                        val account = accounts.current?.accountKey
                        val kindOf =
                            if (account == null) {
                                emptyMap()
                            } else {
                                val unread = choices.map { it.id }.filterNot { it == WATCH_LATER_ID }
                                signer.rememberPlaylists(account, unread)
                                kinds.of(account, unread)
                            }
                        val thumbnails = covers.await().associate { it.playlist.id to it.playlist.thumbnailUrl }
                        Result.success(
                            choices
                                .filter { it.id == WATCH_LATER_ID || (kindOf[it.id] ?: music) == music }
                                .map { it.copy(thumbnailUrl = thumbnails[it.id].orEmpty()) },
                        )
                    }

                    SignedResult.NotSigned -> {
                        covers.cancel()
                        null
                    }

                    is SignedResult.Expired, is SignedResult.Failed -> {
                        covers.cancel()
                        Result.failure(IllegalStateException("$result"))
                    }
                }
            }

        override suspend fun create(
            title: String,
            description: String,
            music: Boolean,
            videoIds: List<String>,
        ): String? {
            val account = accounts.current?.accountKey ?: return null
            val fields =
                buildJsonObject {
                    put("title", title)
                    if (description.isNotBlank()) put("description", description)
                    put("privacyStatus", PlaylistPrivacy.PRIVATE.name)
                    if (videoIds.isNotEmpty()) putJsonArray("videoIds") { videoIds.forEach { add(it) } }
                }
            val result =
                if (music) {
                    accounts.call("playlist/create", fields, CallPurpose.PERSONAL, YouTubeClient.WEB_REMIX, YouTubeAccounts.MUSIC_HOST)
                } else {
                    accounts.call("playlist/create", fields, CallPurpose.PERSONAL)
                }
            val id =
                (result as? SignedResult.Ok)
                    ?.body
                    ?.get("playlistId")
                    ?.stringOrNull()
                    ?.takeIf(String::isNotBlank) ?: return null
            kinds.remember(account, mapOf(id to music))
            signer.rememberPlaylists(account, listOf(id))
            library.forgetPlaylists()
            return id
        }

        override suspend fun setSaved(
            playlistId: String,
            videoId: String,
            saved: Boolean,
        ): Boolean {
            if (!accounts.editPlaylist(playlistId, videoId, saved)) return false
            playlistCache.trimMemory()
            if (playlistId == WATCH_LATER_ID) library.forget(AccountList.WATCH_LATER)
            return true
        }

        private companion object {
            const val WATCH_LATER_ID = "WL"
        }
    }
